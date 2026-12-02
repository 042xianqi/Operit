'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path').posix;
const vm = require('node:vm');
const crypto = require('node:crypto');
const source = fs.readFileSync(require('node:path').resolve(__dirname, '../../tools/sandboxpackage_dev_install_or_update.js'), 'utf8');
const root = '/sdcard/Download/Operit/skills/SandboxPackage_DEV';
const docsRelative = 'references/toolpkg_developer_documentation';
const blob = bytes => crypto.createHash('sha1').update(Buffer.from('blob ' + bytes.length + '\0')).update(bytes).digest('hex');

// 内存文件系统只模拟桥边界，运行实际安装器以覆盖快照、并行下载与目录切换。
async function install(options = {}) {
  const files = new Map();
  const directories = new Set(['/']);
  const downloads = [];
  let active = 0;
  let publishFailed = false;
  const mkdir = directory => {
    let current = path.normalize(directory);
    while (!directories.has(current)) { directories.add(current); current = path.dirname(current); }
  };
  const put = (name, content) => { mkdir(path.dirname(name)); files.set(name, Buffer.from(content)); };
  if (!options.fresh) {
    put(root + '/SKILL.md', 'previous-skill');
    put(root + '/scripts/custom.js', 'custom script');
    put(root + '/types/stale.d.ts', 'old types');
    put(root + '/' + docsRelative + '/obsolete.md', 'old docs');
    put(root + '/references/SCRIPT_DEV_GUIDE.md', 'legacy guide');
  }
  class File {
    constructor(parent, name) { this.path = path.normalize(name === undefined ? String(parent) : path.join(String(parent), name)); }
    toString() { return this.path; }
    getAbsolutePath() { return this.path; }
    toPath() { return this.path; }
    getName() { return path.basename(this.path); }
    getParentFile() { return new File(path.dirname(this.path)); }
    exists() { return files.has(this.path) || directories.has(this.path); }
    isFile() { return files.has(this.path); }
    isDirectory() { return directories.has(this.path); }
    length() { return files.has(this.path) ? files.get(this.path).length : 0; }
    mkdirs() { const existed = this.exists(); mkdir(this.path); return !existed; }
    listFiles() {
      if (!this.isDirectory()) return null;
      const names = new Set([...files.keys(), ...directories].filter(name => name !== this.path && path.dirname(name) === this.path));
      return [...names].sort().map(name => new File(name));
    }
    renameTo(target) {
      if (options.failPublish && !publishFailed && this.path.includes('/.skill-install/') && target.path === root) {
        publishFailed = true;
        return false;
      }
      if (!this.exists() || target.exists() || !directories.has(path.dirname(target.path))) return false;
      const relocate = name => target.path + name.slice(this.path.length);
      for (const [name, bytes] of [...files]) if (name === this.path || name.startsWith(this.path + '/')) {
        files.delete(name); files.set(relocate(name), bytes);
      }
      for (const name of [...directories]) if (name === this.path || name.startsWith(this.path + '/')) {
        directories.delete(name); directories.add(relocate(name));
      }
      return true;
    }
  }
  class FileOutputStream {
    constructor(file) {
      this.path = file.path;
      if (!directories.has(path.dirname(file.path))) throw Error('missing parent directory');
      files.set(file.path, Buffer.alloc(0));
    }
    close() {}
  }
  const docs = new Map([
    ['index.md', Buffer.from('# 文档入口\n')], ['README.md', Buffer.from('README')],
    ['LICENSE', Buffer.from('license')], ['new_chapter/deep/topic.md', Buffer.from('完整中文正文😀\n')],
    ['new_chapter/images/icon.bin', Buffer.from([0, 128, 255, 10])]
  ]);
  if (options.missingIndex) docs.delete('index.md');
  if (options.invalidPath) docs.set('../escape.md', Buffer.from('invalid'));
  const examples = new Map([
    ['app/src/main/assets/packages/example.js', Buffer.from('exports.main = () => 1;')],
    ['app/src/main/assets/packages/nested/example.toolpkg', Buffer.from([80, 75, 3, 4])]
  ]);
  const assets = new Map([
    ['sandboxpackage-dev/SKILL.md', Buffer.from('current-skill')],
    ['sandboxpackage-dev/scripts/install_or_update.js', Buffer.from(source)],
    ['sandboxpackage-dev/types/index.d.ts', Buffer.from('export {};')],
    ['sandboxpackage-dev/types/core.d.ts', Buffer.from('export const value: number;')]
  ]);
  const repositories = [
    { name: '3316891527/OperitAI-Toolpkg-Dev-Docs', sha: 'a'.repeat(40), files: docs },
    { name: '3316891527/Operit', sha: 'b'.repeat(40), files: examples }
  ];
  const routes = new Map();
  const contentByUrl = new Map();
  for (const repo of repositories) {
    const api = 'https://api.github.com/repos/' + repo.name;
    routes.set(api + '/branches/main', { commit: { sha: repo.sha } });
    routes.set(api + '/git/trees/' + repo.sha + '?recursive=1', {
      truncated: options.truncated === true && repo === repositories[0],
      tree: [...repo.files].map(([name, bytes]) => ({ path: name, type: 'blob', mode: '100644', size: bytes.length, sha: blob(bytes) }))
    });
    for (const [name, bytes] of repo.files) {
      contentByUrl.set('https://cdn.jsdelivr.net/gh/' + repo.name + '@' + repo.sha + '/' + name.split('/').map(encodeURIComponent).join('/'), bytes);
    }
  }
  const javaTypes = {
    'java.io.File': File,
    'java.io.FileOutputStream': FileOutputStream,
    'java.nio.file.Files': {
      copy(name, output) { assert.ok(files.has(name)); put(output.path, files.get(name)); },
      isSymbolicLink() { return false; }
    },
    'java.util.UUID': { randomUUID: () => 'fixture-install' },
    'com.ai.assistance.operit.util.SandboxPackageInstallerFiles': {
      verifyGitBlob(name, expectedSize, expectedSha) {
        assert.ok(files.has(name), 'download must exist');
        const bytes = files.get(name);
        if (bytes.length !== expectedSize) throw Error('Downloaded size mismatch: ' + name);
        if (blob(bytes) !== expectedSha) throw Error('Downloaded content mismatch: ' + name);
      }
    },
    'com.ai.assistance.operit.util.AssetCopyUtils': { INSTANCE: {
      copyAssetToFile(_context, name, target) {
        if (options.missingAsset || !assets.has(name)) throw Error('missing bundled asset: ' + name);
        put(target.path, assets.get(name));
      },
      copyAssetDirRecursive(_context, prefix, target) {
        for (const [name, bytes] of assets) if (name.startsWith(prefix + '/')) put(target.path + name.slice(prefix.length), bytes);
      }
    } }
  };
  let finish;
  const complete = new Promise(resolve => { finish = resolve; });
  const sandbox = vm.createContext({
    console: { log() {}, error() {} },
    Java: {
      type(name) { assert.ok(Object.hasOwn(javaTypes, name), name); return javaTypes[name]; },
      getApplicationContext() { return {}; }
    },
    Tools: {
      Net: { async http({ url }) {
        if (options.apiFailure) return { statusCode: 403, content: 'rate limited' };
        assert.ok(routes.has(url), 'repository requests must use the pinned revision: ' + url);
        return { statusCode: 200, content: JSON.stringify(routes.get(url)) };
      } },
      Files: {
        async download(url, destination) {
          assert.ok(contentByUrl.has(url), url);
          active += 1;
          downloads.push(url);
          try {
            await new Promise(resolve => setImmediate(resolve));
            let bytes = contentByUrl.get(url);
            if (url.endsWith('/index.md') && options.downloadFailure) return { successful: false, details: 'HTTP 404' };
            if (url.endsWith('/index.md') && options.partial) bytes = bytes.subarray(1);
            if (url.endsWith('/index.md') && options.corrupt) { bytes = Buffer.from(bytes); bytes[0] ^= 1; }
            put(destination, bytes);
            return { successful: true };
          } finally { active -= 1; }
        },
        async write(name, content) {
          if (options.manifestFailure) return { successful: false, details: 'disk full' };
          put(name, content);
          return { successful: true };
        }
      }
    },
    complete(value) { finish({ value: JSON.parse(JSON.stringify(value)), files, downloads, activeAtComplete: active }); }
  });
  vm.runInContext(source, sandbox, { filename: 'install_or_update.js' });
  return complete;
}

function originalIsIntact(result) {
  assert.equal(result.value.success, false);
  assert.equal(result.files.get(root + '/SKILL.md').toString(), 'previous-skill');
  assert.equal(result.files.get(root + '/' + docsRelative + '/obsolete.md').toString(), 'old docs');
  assert.equal(result.activeAtComplete, 0);
}

test('完整同步新增章节、二进制素材与仓库根文件，并保留自定义文件和原目录', async () => {
  const result = await install();
  assert.equal(result.value.success, true);
  assert.equal(result.value.data.documentation_count, 5);
  assert.equal(result.value.data.documentation_verified_count, 5);
  assert.equal(result.value.data.builtin_example_count, 2);
  assert.equal(result.value.data.type_count, 2);
  assert.equal(result.files.get(root + '/scripts/custom.js').toString(), 'custom script');
  assert.equal(result.files.has(root + '/types/stale.d.ts'), false);
  assert.equal(result.files.has(root + '/references/SCRIPT_DEV_GUIDE.md'), false);
  assert.equal(result.files.get(root + '/' + docsRelative + '/new_chapter/deep/topic.md').toString(), '完整中文正文😀\n');
  assert.deepEqual(result.files.get(root + '/' + docsRelative + '/new_chapter/images/icon.bin'), Buffer.from([0, 128, 255, 10]));
  assert.equal(result.files.get(result.value.data.backup_root + '/SKILL.md').toString(), 'previous-skill');
  const manifest = JSON.parse(result.files.get(root + '/install-manifest.json'));
  assert.equal(manifest.documentation_revision, 'a'.repeat(40));
  assert.equal(manifest.example_revision, 'b'.repeat(40));
  assert.equal(result.activeAtComplete, 0);
});

test('首次安装可创建完整技能且不虚构旧版本备份', async () => {
  const result = await install({ fresh: true });
  assert.equal(result.value.success, true);
  assert.equal(result.value.data.backup_root, null);
});

test('拒绝截断的目录树', async () => { const result = await install({ truncated: true }); originalIsIntact(result); assert.equal(result.downloads.length, 0); });
test('拒绝仓库中的上级目录路径', async () => { const result = await install({ invalidPath: true }); originalIsIntact(result); assert.equal(result.downloads.length, 0); });
test('文档入口缺失时不发布技能', async () => { originalIsIntact(await install({ missingIndex: true })); });
test('API 失败时保留原技能并报告真实 HTTP 错误', async () => { const result = await install({ apiFailure: true }); originalIsIntact(result); assert.match(result.value.message, /HTTP 403/); });
test('下载失败后等待全部在途任务结束，原技能保持完整', async () => { const result = await install({ downloadFailure: true }); originalIsIntact(result); assert.match(result.value.message, /HTTP 404/); });
test('拒绝下载长度不完整的文件', async () => { const result = await install({ partial: true }); originalIsIntact(result); assert.match(result.value.message, /size mismatch/); });
test('拒绝长度相同但内容不一致的文件', async () => { const result = await install({ corrupt: true }); originalIsIntact(result); assert.match(result.value.message, /content mismatch/); });
test('安装清单写入失败时不发布', async () => { originalIsIntact(await install({ manifestFailure: true })); });
test('目录切换失败时恢复原目录并报告失败', async () => { originalIsIntact(await install({ failPublish: true })); });
test('缺少同版本内置资产时明确失败', async () => { const result = await install({ missingAsset: true }); originalIsIntact(result); assert.equal(result.downloads.length, 0); });
