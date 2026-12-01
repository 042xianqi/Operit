const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const vm = require('node:vm');
const { test, after } = require('node:test');

const root = path.resolve(__dirname, '../..');
const exampleSource = fs.readFileSync(path.join(root, 'plugins/examples/code_runner.js'), 'utf8');
const bundledSource = fs.readFileSync(path.join(root, 'app/src/main/assets/packages/code_runner.js'), 'utf8');
const fixture = fs.mkdtempSync(path.join(os.tmpdir(), 'operit-code-runner-ci-'));
const parentDirectories = [];
let commandNumber = 0;
after(() => fs.rmSync(fixture, { recursive: true, force: true }));

function result(command, options, output = 'ok', exitCode = 0) {
  return { command, output, exitCode, executorKey: options.executorKey, timedOut: false };
}

// 只在仓库工作流运行短小的 Bash/Python/Node 用例；超时精确终止该测试进程组。
function executeBash(command, options) {
  return new Promise((resolve, reject) => {
    const marker = `OPERIT_CI_PARENT_${++commandNumber}_`;
    const instrumented = `${command}\noperit_ci_status=$?\nprintf '\\036${marker}%s\\037' "$PWD" >&2\nexit "$operit_ci_status"\n`;
    const child = spawn('bash', ['-s'], { cwd: fixture, detached: true });
    let output = '';
    let timedOut = false;
    child.stdout.on('data', data => { output += data.toString(); });
    child.stderr.on('data', data => { output += data.toString(); });
    const deadline = setTimeout(() => {
      timedOut = true;
      try { process.kill(-child.pid, 'SIGKILL'); } catch (error) {
        if (error.code !== 'ESRCH') reject(error);
      }
    }, Math.min(options.timeoutMs, 30000));
    child.on('error', error => { clearTimeout(deadline); reject(error); });
    child.on('close', code => {
      clearTimeout(deadline);
      const state = new RegExp(`\\x1e${marker}([^\\x1f]*)\\x1f`, 'g');
      output = output.replace(state, (_, directory) => {
        parentDirectories.push(directory);
        return '';
      });
      if (timedOut) {
        reject(Object.assign(new Error('CI command timed out'), { data: { output, timedOut: true } }));
      } else {
        resolve(result(command, options, output, code === null ? 128 : code));
      }
    });
    child.stdin.on('error', error => {
      if (error.code !== 'EPIPE') reject(error);
    });
    child.stdin.end(instrumented);
  });
}

function loadRunner(execute = executeBash) {
  const calls = [];
  const errors = [];
  const completions = [];
  const context = vm.createContext({
    exports: {},
    console: { log() {}, warn() {}, error: (...args) => errors.push(args) },
    complete: value => completions.push(value),
    Tools: {
      Files: { read: async file => ({ content: fs.readFileSync(file, 'utf8') }) },
      System: { terminal: { hiddenExec: async (command, options) => {
        calls.push({ command, options });
        return execute(command, options);
      } } },
    },
  });
  vm.runInContext(bundledSource, context, { timeout: 1000 });
  return { runner: vm.runInContext('codeRunner', context), exports: context.exports, calls, errors, completions };
}

function mockTerminal(intercept = () => undefined) {
  let directories = 0;
  return async (command, options) => {
    const intercepted = await intercept(command, options);
    if (intercepted !== undefined) return intercepted;
    if (command.includes('mktemp -d ')) {
      return result(command, options, `/tmp/operit-code-runner.${String(++directories).padStart(8, '0')}\n`);
    }
    return result(command, options);
  };
}

const isWrite = command => command.includes("printf '%s'") && command.includes('/main.py');
const isCleanup = command => command.includes('rm -rf -- ');
const isPythonExecution = command => command.includes('~/.code_runner/py/bin/python ') && !command.includes('if [ ! -x ');

test('packaged and example JavaScript copies stay identical', () => {
  assert.equal(bundledSource, exampleSource);
});

test('package exports expose only the unified runner and dependency installers', () => {
  const loaded = loadRunner(mockTerminal());
  assert.deepEqual(Object.keys(loaded.exports).sort(), ['install_node_packages', 'install_python_packages', 'run']);
  assert.ok(Object.values(loaded.exports).every(tool => typeof tool === 'function'));
  assert.equal(loaded.calls.length, 0);
});

test('Python preserves EOF lines, frame markers, quotes and shell text', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const marker = path.join(fixture, 'must-not-exist');
  const payload = ['begin', 'EOF', 'OPERIT_CODE_RUNNER_COMMAND', 'OPERIT_CODE_RUNNER_COMMAND_',
    `$(touch ${marker})`, '$HOME', "中文 ' quotes and `backticks`", 'end'].join('\n');
  const script = `text = r"""${payload}"""\nprint(text)`;
  assert.equal(await loaded.runner.run({ lang: 'python', code: script }), payload);
  assert.equal(fs.existsSync(marker), false);
});

test('concurrent Python calls keep separate files through cleanup', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  await loaded.runner.run({ lang: 'python', code: "print('warmup')" });
  const makeScript = label => `from pathlib import Path\nimport time\ntime.sleep(0.1)\nassert ${JSON.stringify(label)} in Path(__file__).read_text()\nprint(${JSON.stringify(label)})\nprint(__file__)`;
  const values = await Promise.all(['FIRST', 'SECOND'].map(label => loaded.runner.run({ lang: 'python', code: makeScript(label) })));
  const files = values.map(value => value.split('\n')[1]);
  assert.equal(values[0].split('\n')[0], 'FIRST');
  assert.equal(values[1].split('\n')[0], 'SECOND');
  assert.notEqual(files[0], files[1]);
  for (const file of files) assert.equal(fs.existsSync(path.dirname(file)), false);
});

test('successful output containing error keywords is returned unchanged', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const text = 'failed Error: unable command not found No such file or directory';
  assert.equal(await loaded.runner.run({ lang: 'python', code: `print(${JSON.stringify(text)})` }), text);
});

test('Python failure still cleans its private directory', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  await assert.rejects(loaded.runner.run({ lang: 'python', code: "print(__file__, flush=True)\nraise RuntimeError('expected failure')" }), error => {
    const source = error.message.match(/(\/[^\n]+\/operit-code-runner\.[A-Za-z0-9]{8}\/main\.py)/);
    assert.ok(source);
    assert.equal(fs.existsSync(path.dirname(source[1])), false);
    return /expected failure/.test(error.message);
  });
});

test('existing Python file paths and argument arrays are quoted', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const file = path.join(fixture, "quoted sample's file.py");
  const source = 'import json,sys\nprint(json.dumps(sys.argv[1:], ensure_ascii=False))\n';
  fs.writeFileSync(file, source);
  const args = ['with spaces', "quote's", '$HOME', '中文'];
  const output = await loaded.runner.run({ lang: 'python', file_path: file, config: { flags: ['-u'], args } });
  assert.deepEqual(JSON.parse(output), args);
  assert.equal(fs.readFileSync(file, 'utf8'), source);
});

test('noninteractive execution receives EOF on standard input', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  assert.equal(await loaded.runner.run({ lang: 'python', code: "import sys\nprint(sys.stdin.read() == '')" }), 'True');
});

test('a literal quote flag reaches the interpreter and failure still cleans up', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  await assert.rejects(loaded.runner.run({ lang: 'python', code: "print('unreachable')", config: { flags: ["'"] } }), error => {
    assert.match(error.message, /Python 脚本执行失败/);
    assert.match(error.message, /can't open file/);
    assert.doesNotMatch(error.message, /unexpected EOF/);
    return true;
  });
  assert.ok(loaded.calls.some(call => isCleanup(call.command) && call.options.timeoutMs === 5000));
});

test('Node temporary scripts keep resolving persistent workspace dependencies', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const filename = await loaded.runner.run({ lang: 'javascript', code: 'console.log(__filename);' });
  const workspace = path.dirname(path.dirname(filename));
  const modules = path.join(workspace, 'node_modules');
  fs.mkdirSync(modules, { recursive: true });
  const module = fs.mkdtempSync(path.join(modules, 'operit_code_runner_ci_'));
  try {
    fs.writeFileSync(path.join(module, 'index.js'), "module.exports = 'dependency resolved';\n");
    const output = await loaded.runner.run({ lang: 'javascript', code: `console.log(require(${JSON.stringify(path.basename(module))}));` });
    assert.equal(output, 'dependency resolved');
  } finally {
    fs.rmSync(module, { recursive: true, force: true });
  }
  assert.equal(fs.existsSync(path.dirname(filename)), false);
});

test('shell state stays in the child instead of the hidden parent context', () => {
  assert.ok(parentDirectories.length > 0);
  assert.ok(parentDirectories.every(directory => directory === fixture));
});

test('all terminal language entrypoints use distinct temporary artifacts', async () => {
  const loaded = loadRunner(mockTerminal());
  const languages = ['python', 'javascript', 'ruby', 'go', 'rust', 'c', 'cpp'];
  for (const lang of languages) {
    assert.equal(await loaded.runner.run({ lang, code: 'source' }), 'ok');
    assert.equal(await loaded.runner.run({ lang, file_path: "/tmp/user's source file" }), 'ok');
  }
  const allocations = loaded.calls.filter(call => call.command.includes('mktemp -d '));
  const cleanups = loaded.calls.filter(call => isCleanup(call.command));
  assert.equal(allocations.length, 11);
  assert.equal(cleanups.length, 11);
  assert.equal(new Set(cleanups.map(call => call.command)).size, 11);
  assert.ok(cleanups.every(call => call.options.timeoutMs === 5000));
  assert.ok(cleanups.every(call => !call.command.includes("user's source file")));
});

test('write failure prevents running an interpreter and still cleans up', async () => {
  const loaded = loadRunner(mockTerminal((command, options) => isWrite(command) ? result(command, options, 'write failed', 1) : undefined));
  await assert.rejects(loaded.runner.run({ lang: 'python', code: 'source' }), /写入代码文件失败/);
  assert.equal(loaded.calls.some(call => isPythonExecution(call.command)), false);
  assert.ok(loaded.calls.some(call => isCleanup(call.command)));
});

test('invalid temporary directory output is rejected before operation or cleanup', async () => {
  const invalid = ['', '/', '/tmp', 'relative/path', '/tmp/operit-code-runner.short',
    '/tmp/operit-code-runner.12345678/..', '/tmp/operit-code-runner.12345678\n/unexpected'];
  for (const directory of invalid) {
    const loaded = loadRunner(mockTerminal((command, options) => command.includes('mktemp -d ') ? result(command, options, directory) : undefined));
    await assert.rejects(loaded.runner.run({ lang: 'python', code: 'source' }), /无效路径/);
    assert.equal(loaded.calls.some(call => isWrite(call.command) || isCleanup(call.command)), false);
  }
});

test('temporary directory allocation failure prevents operation and cleanup', async () => {
  const loaded = loadRunner(mockTerminal((command, options) => command.includes('mktemp -d ') ? result(command, options, 'permission denied', 1) : undefined));
  await assert.rejects(loaded.runner.run({ lang: 'python', code: 'source' }), /创建临时工作目录失败/);
  assert.equal(loaded.calls.some(call => isWrite(call.command) || isCleanup(call.command)), false);
});

test('cleanup timeout has a short deadline and preserves successful output', async () => {
  const loaded = loadRunner(mockTerminal(command => {
    if (isCleanup(command)) throw new Error('cleanup timed out');
  }));
  assert.equal(await loaded.runner.run({ lang: 'python', code: 'source' }), 'ok');
  assert.ok(loaded.calls.some(call => isCleanup(call.command) && call.options.timeoutMs === 5000));
  assert.ok(loaded.errors.some(args => String(args[0]).includes('清理失败')));
});

test('nonzero cleanup exit preserves successful output and records the error', async () => {
  const loaded = loadRunner(mockTerminal((command, options) => isCleanup(command) ? result(command, options, 'permission denied', 1) : undefined));
  assert.equal(await loaded.runner.run({ lang: 'python', code: 'source' }), 'ok');
  assert.ok(loaded.errors.some(args => String(args[0]).includes('清理失败')));
});

test('cleanup failure cannot replace the original execution error', async () => {
  const execution = new Error('original execution error');
  const loaded = loadRunner(mockTerminal(command => {
    if (isPythonExecution(command)) throw execution;
    if (isCleanup(command)) throw new Error('cleanup error');
  }));
  await assert.rejects(loaded.runner.run({ lang: 'python', code: 'source' }), error => error === execution);
});

test('a timeout result is never accepted as a successful execution', async () => {
  const loaded = loadRunner(mockTerminal((command, options) => isPythonExecution(command) ? { ...result(command, options), timedOut: true } : undefined));
  await assert.rejects(loaded.runner.run({ lang: 'python', code: 'source' }), error => {
    assert.match(error.message, /已超时/);
    assert.equal(error.data.timedOut, true);
    assert.equal(error.data.output, 'ok');
    return true;
  });
  assert.ok(loaded.calls.some(call => isCleanup(call.command)));
});

test('exported tool errors preserve SDK timeout data and partial output', async () => {
  const failure = Object.assign(new Error('execution timed out'), { data: { timedOut: true, output: 'partial output' } });
  const loaded = loadRunner(mockTerminal(command => {
    if (isPythonExecution(command)) throw failure;
  }));
  await loaded.exports.run({ lang: 'python', code: 'source' });
  assert.equal(loaded.completions.length, 1);
  assert.equal(loaded.completions[0].success, false);
  assert.equal(loaded.completions[0].message, failure.message);
  assert.equal(loaded.completions[0].data, failure.data);
});

// 所有执行回归统一调用 run，继续验证帮助、参数保真与执行前校验。
test('unified help describes actual options without starting a terminal or running code', async () => {
  const loaded = loadRunner(mockTerminal(() => { throw new Error('help must not execute'); }));
  const all = await loaded.runner.run({ action: 'help' });
  assert.deepEqual(Array.from(Object.keys(all.languages)).sort(), ['c', 'cpp', 'go', 'javascript', 'python', 'ruby', 'rust']);
  const python = await loaded.runner.run({ action: 'help', lang: 'python' });
  assert.deepEqual(Array.from(Object.keys(python.languages)), ['python']);
  assert.match(python.languages.python.environment, /virtualenv/);
  assert.equal(loaded.calls.length, 0);
  assert.equal(typeof loaded.exports.run, 'function');
});

const runtime = {
  __operit_package_name: 'code_runner', __operit_toolpkg_runtime_kind: 'sandbox',
  __operit_package_lang: 'zh-CN', __operit_package_chat_id: 'chat',
  __operit_package_state: 'default', __operit_package_caller_name: 'caller',
  __operit_package_caller_card_id: 'card',
};

// 对应详情页经 JsToolManager 和 JSONObject 转换后的五个字段，包含未填写的输入框。
function detailsParams(entered) {
  return { ...runtime, action: '', lang: '', code: '', file_path: '', config: null, ...entered };
}

test('public runner tools accept host language and package metadata', async () => {
  const loaded = loadRunner(mockTerminal((command, options) => {
    if (isPythonExecution(command)) return result(command, options, 'hello');
  }));

  await loaded.exports.run({ action: 'help', ...runtime });
  assert.equal(loaded.completions[0].success, true, loaded.completions[0].message);
  assert.equal(loaded.completions[0].data.tool, 'code_runner:run');
  assert.equal(loaded.calls.length, 0);

  await loaded.exports.run({ action: 'run', lang: 'python', code: 'print("hello")', ...runtime });
  assert.equal(loaded.completions[1].success, true, loaded.completions[1].message);
  assert.equal(loaded.completions[1].data, 'hello');
  assert.ok(loaded.calls.some(call => isPythonExecution(call.command)));

  await loaded.exports.install_node_packages({ packages: 'fixture-node', ...runtime });
  await loaded.exports.install_python_packages({ packages: 'fixture-python', ...runtime });
  assert.deepEqual(loaded.completions.map(completion => completion.success), [true, true, true, true]);
  assert.ok(loaded.calls.some(call => call.command.includes("pnpm add --save 'fixture-node'")));
  assert.ok(loaded.calls.some(call => call.command.includes('-m pip install') && call.command.includes("'fixture-python'")));
});

test('details form returns general and language help without terminal calls', async () => {
  const loaded = loadRunner(mockTerminal());
  for (const [lang, expected] of [
    ['', ['c', 'cpp', 'go', 'javascript', 'python', 'ruby', 'rust']],
    ['python', ['python']],
  ]) {
    await loaded.exports.run(detailsParams({ action: 'help', lang }));
    const reply = loaded.completions.at(-1);
    assert.equal(reply.success, true, reply.message);
    assert.equal(reply.data.tool, 'code_runner:run');
    assert.deepEqual(Object.keys(reply.data.languages).sort(), expected);
  }
  assert.equal(loaded.calls.length, 0);
});

test('details form executes inline Python and an existing Python file', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  await loaded.exports.run(detailsParams({ lang: 'python', code: 'print("h")' }));
  const inline = loaded.completions[0];
  assert.equal(inline.success, true, inline.message);
  assert.equal(inline.data, 'h');

  const file = path.join(fixture, "form's file.py ");
  const args = ['', 'with spaces', 'a|b'];
  fs.writeFileSync(file, 'import json, sys\nprint(json.dumps(sys.argv[1:]))\n');
  await loaded.exports.run(detailsParams({ action: 'run', lang: 'python', file_path: file, config: { flags: ['-u'], args } }));
  const existing = loaded.completions[1];
  assert.equal(existing.success, true, existing.message);
  assert.deepEqual(JSON.parse(existing.data), args);
});

test('details form reports missing and conflicting fields before execution', async () => {
  const loaded = loadRunner(mockTerminal());
  for (const [entered, message] of [
    [{}, /必须提供 lang/],
    [{ lang: 'python' }, /必须且只能提供一个/],
    [{ lang: 'python', code: 'source', file_path: '/tmp/example.py' }, /必须且只能提供一个/],
    [{ action: 'help', code: 'source' }, /help 只接受/],
    [{ action: 'help', file_path: '/tmp/example.py' }, /help 只接受/],
    [{ action: 'help', config: {} }, /help 只接受/],
    [{ lang: 'python', code: 'source', config: { args: [null] } }, /config\.args/],
  ]) {
    await loaded.exports.run(detailsParams(entered));
    const reply = loaded.completions.at(-1);
    assert.equal(reply.success, false);
    assert.match(reply.message, message);
  }
  assert.equal(loaded.calls.length, 0);
});

test('unified requests reject invalid fields and source/config combinations before execution', async () => {
  const invalid = [
    null, [], {}, { lang: 'bash', code: 'source' }, { action: 'install', lang: 'python', code: 'source' },
    { action: null, lang: 'python', code: 'source' },
    { lang: 'python', code: 'source', file_path: '/tmp/script.py' },
    { lang: 'python', code: 42 }, { lang: 'python', file_path: '' },
    { lang: 'python', code: 'source', extra: true },
    { lang: 'python', script: 'source' },
    { lang: 'python', code: 'source', python_flags: '-u' },
    { lang: 'python', code: 'source', config: { script_args: 'a|b' } },
    { lang: 'c', code: 'source', config: { compile_flags: '-O2' } },
    { lang: 'python', code: 'source', __operit_unknown_config: 'typo' },
    { lang: 'python', code: 'source', config: { __operit_package_lang: 'zh-CN' } },
    { lang: 'python', code: 'source', config: '' },
    { lang: 'python', code: 'source', config: false },
    { lang: 'python', code: 'source', config: 0 },
    { lang: 'python', code: 'source', config: [] },
    { lang: 'python', code: 'source', config: { flags: '-u' } },
    { lang: 'python', code: 'source', config: { flags: [1] } },
    { lang: 'python', code: 'source', config: { args: ['ok', null] } },
    { lang: 'python', code: 'source', config: { timeout: 5 } },
    { lang: 'python', code: 'source', config: { runtime: 'node' } },
    { lang: 'javascript', code: 'source', config: { runtime: 'browser' } },
    { lang: 'javascript', code: 'source', config: { runtime: 'sandbox', args: ['x'] } },
    { lang: 'javascript', code: 'source', config: { runtime: 'sandbox', flags: ['-u'] } },
    { lang: 'rust', code: 'source', config: { flags: ['--profile=custom'] } },
    { lang: 'python', code: 'source', config: { args: ['a\0b'] } },
    { lang: 'python', code: 'a\0b' },
    { action: 'help', lang: 'python', code: 'must not run' },
    { action: 'help', config: {} },
  ];
  for (const params of invalid) {
    const loaded = loadRunner(mockTerminal());
    await assert.rejects(loaded.runner.run(params), { name: 'Error' }, JSON.stringify(params));
    assert.equal(loaded.calls.length, 0);
  }
});

test('unified JavaScript selects sandbox explicitly and defaults to Node', async () => {
  const sandbox = loadRunner();
  assert.equal(await sandbox.runner.run({ lang: 'javascript', code: 'return 42;', config: { runtime: 'sandbox' } }), 'Return value: 42');
  const file = path.join(fixture, 'unified-sandbox.js');
  fs.writeFileSync(file, 'return 43;');
  assert.equal(await sandbox.runner.run({ lang: 'javascript', file_path: file, config: { runtime: 'sandbox' } }), 'Return value: 43');
  assert.equal(sandbox.calls.length, 0);
  const node = loadRunner(mockTerminal());
  assert.equal(await node.runner.run({ lang: 'javascript', code: 'console.log(42)' }), 'ok');
  assert.ok(node.calls.some(call => call.command.includes('NODE_PATH=') && call.command.includes(' node ')));
});

test('unified Python preserves empty args, literal pipes and shell metacharacters', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const marker = path.join(fixture, 'unified-must-not-exist');
  const args = ['', 'a|b', 'with spaces', "quote's", `$(touch ${marker})`, '`echo literal`', '$HOME', '中文'];
  const code = '\nfrom pathlib import Path\nimport json,sys\nprint(json.dumps([Path(__file__).read_text(), sys.argv[1:]], ensure_ascii=False))\n\n';
  const output = await loaded.runner.run({
    lang: 'python', code,
    config: { flags: ['-u'], args },
  });
  assert.deepEqual(JSON.parse(output), [code, args]);
  assert.equal(fs.existsSync(marker), false);
});

test('unified file input preserves its bytes and arguments', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const file = path.join(fixture, "unified quoted's file.py");
  const source = 'import json,sys\nprint(json.dumps(sys.argv[1:]))\n';
  fs.writeFileSync(file, source);
  const args = ['', 'x|y'];
  const output = await loaded.runner.run({ lang: 'python', file_path: file, config: { args } });
  assert.deepEqual(JSON.parse(output), args);
  assert.equal(fs.readFileSync(file, 'utf8'), source);
});

test('unified flags are single shell arguments rather than command fragments', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const marker = path.join(fixture, 'flag-must-not-exist');
  await assert.rejects(loaded.runner.run({ lang: 'python', code: 'print(42)', config: { flags: [`-u; touch ${marker}`] } }));
  assert.equal(fs.existsSync(marker), false);
  assert.ok(loaded.calls.some(call => isCleanup(call.command)));
});

test('unified Node forwards arrays after the script without changing empty values', { timeout: 60000 }, async () => {
  const loaded = loadRunner();
  const args = ['', 'a|b', 'with spaces', '$HOME'];
  const output = await loaded.runner.run({ lang: 'javascript', code: 'console.log(JSON.stringify(process.argv.slice(2)))', config: { flags: ['--no-warnings'], args } });
  assert.deepEqual(JSON.parse(output), args);
});

test('unified dispatch covers inline and file sources for every terminal language', async () => {
  for (const lang of ['javascript', 'python', 'ruby', 'go', 'rust', 'c', 'cpp']) {
    const loaded = loadRunner(mockTerminal());
    assert.equal(await loaded.runner.run({ lang, code: 'source', config: { args: ['a|b', ''] } }), 'ok');
    assert.equal(await loaded.runner.run({ lang, file_path: "/tmp/user's source", config: { args: ['a|b', ''] } }), 'ok');
    const executions = loaded.calls.filter(call => call.command.includes("'a|b' ''"));
    assert.equal(executions.length, 2, lang);
  }
});

test('unified omitted flags use defaults and explicit empty arrays clear them', async () => {
  for (const lang of ['c', 'cpp', 'rust']) {
    const fresh = loadRunner(mockTerminal());
    await fresh.runner.run({ lang, code: 'source', config: { flags: [] } });
    const compilation = fresh.calls.find(call => /(?:gcc |g\+\+ |cargo build )/.test(call.command));
    assert.ok(compilation);
    assert.doesNotMatch(compilation.command, /-O3|--release/);
    if (lang === 'rust') assert.ok(fresh.calls.some(call => call.command.includes('/target/debug/')));
    const defaults = loadRunner(mockTerminal());
    await defaults.runner.run({ lang, code: 'source' });
    const compilationWithDefaults = defaults.calls.find(call => /(?:gcc |g\+\+ |cargo build )/.test(call.command));
    assert.match(compilationWithDefaults.command, lang === 'rust' ? /--release/ : /-O3/);
    if (lang === 'rust') assert.ok(defaults.calls.some(call => call.command.includes('/target/release/')));
  }
});

test('unified Rust short release flag selects the matching output directory', async () => {
  const loaded = loadRunner(mockTerminal());
  await loaded.runner.run({ lang: 'rust', code: 'source', config: { flags: ['-r'] } });
  assert.ok(loaded.calls.some(call => call.command.includes('/target/release/temp_rust_script')));
});
