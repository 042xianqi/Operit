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
const examplesPrefix = 'app/src/main/assets/packages/';
const docsRevision = 'a'.repeat(40);
const examplesRevision = 'b'.repeat(40);
const examplesTree = 'c'.repeat(40);
const docsArchiveUrl = 'https://codeload.github.com/3316891527/OperitAI-Toolpkg-Dev-Docs/zip/' + docsRevision;
const examplesArchiveUrl = 'https://codeload.github.com/3316891527/Operit/zip/' + examplesTree;
const blob = bytes => crypto.createHash('sha1').update(Buffer.from('blob ' + bytes.length + '\0')).update(bytes).digest('hex');

// 用内存文件系统和 ZIP 条目模拟 Java 桥，运行实际安装器验证快照和发布。
async function install(options = {}) {
  const files = new Map();
  const directories = new Set(['/']);
  const downloads = [];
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
  class FileInputStream {
    constructor(file) { this.path = file.path; assert.ok(files.has(this.path)); }
    close() {}
  }
  class FileOutputStream {
    constructor(file) {
      this.path = file.path;
      if (!directories.has(path.dirname(file.path))) throw Error('missing parent directory');
      files.set(file.path, Buffer.alloc(0));
    }
    getChannel() {
      return { transferFrom: (source, position, count) => {
        const current = files.get(this.path);
        assert.equal(position, current.length);
        // 模拟 FileChannel 单次只返回部分可用字节。
        const chunk = source.chunk(Math.min(count, 11));
        put(this.path, Buffer.concat([current, chunk]));
        return chunk.length;
      } };
    }
    close() {}
  }
  const docs = new Map([
    ['index.md', Buffer.from('# 文档入口\n')], ['README.md', Buffer.alloc(0)],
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
    { name: '3316891527/OperitAI-Toolpkg-Dev-Docs', prefix: '', revision: docsRevision,
      archiveRef: docsRevision, archiveUrl: docsArchiveUrl, files: docs },
    { name: '3316891527/Operit', prefix: examplesPrefix, revision: examplesRevision,
      archiveRef: examplesTree, archiveUrl: examplesArchiveUrl, files: examples }
  ];
  const routes = new Map();
  const archives = new Map();
  for (const repo of repositories) {
    const api = 'https://api.github.com/repos/' + repo.name;
    routes.set(api + '/branches/main', { commit: { sha: repo.revision } });
    const tree = [...repo.files].map(([name, bytes]) => ({ path: name, type: 'blob', mode: '100644', size: bytes.length, sha: blob(bytes) }));
    if (repo.prefix && !options.missingSubtree) {
      tree.unshift({ path: repo.prefix.slice(0, -1), type: 'tree', mode: '040000', sha: repo.archiveRef });
    }
    routes.set(api + '/git/trees/' + repo.revision + '?recursive=1', {
      truncated: options.truncated === true && repo.files === docs, tree
    });
    const archiveRoot = repo.name.split('/')[1] + '-' + repo.archiveRef + '/';
    const members = [{ name: archiveRoot, directory: true }];
    for (const [name, original] of repo.files) {
      if (name === 'index.md' && options.missingEntry) continue;
      let bytes = original;
      if (name === 'index.md' && options.partial) bytes = bytes.subarray(1);
      if (name === 'index.md' && options.overlong) bytes = Buffer.concat([bytes, Buffer.from([0])]);
      if (name === 'index.md' && options.corrupt) { bytes = Buffer.from(bytes); bytes[0] ^= 1; }
      members.push({ name: archiveRoot + name.slice(repo.prefix.length), bytes });
    }
    if (repo.files === docs && options.duplicateEntry) members.push({ name: archiveRoot + 'index.md', bytes: docs.get('index.md') });
    if (repo.files === docs && options.extraEntry) members.push({ name: archiveRoot + '../escape.md', bytes: Buffer.from('wrong path') });
    archives.set(repo.archiveUrl, members);
  }
  class Url {
    constructor(url) { assert.ok(archives.has(url), url); this.url = url; }
    openConnection() {
      const url = this.url;
      return {
        setRequestMethod(method) { assert.equal(method, 'GET'); },
        setInstanceFollowRedirects(follow) { assert.equal(follow, false); },
        setConnectTimeout() {},
        setReadTimeout() {},
        getResponseCode() {
          downloads.push(url);
          return url === examplesArchiveUrl && options.downloadFailure ? 403 : 200;
        },
        getInputStream() { return archives.get(url); },
        disconnect() {}
      };
    }
  }
  class BufferedInputStream {
    constructor(members) { this.members = members; }
  }
  class ZipInputStream {
    constructor(input) { this.members = input.members[Symbol.iterator](); }
    getNextEntry() {
      const next = this.members.next();
      if (next.done) return null;
      const member = next.value;
      this.bytes = member.bytes;
      this.offset = 0;
      return { getName: () => member.name, isDirectory: () => member.directory === true };
    }
    chunk(length) {
      const bytes = this.bytes.subarray(this.offset, this.offset + length);
      this.offset += bytes.length;
      return bytes;
    }
    read() {
      const bytes = this.chunk(1);
      return bytes.length === 0 ? -1 : bytes[0];
    }
    close() {}
  }
  const javaTypes = {
    'java.io.File': File,
    'java.io.FileInputStream': FileInputStream,
    'java.io.FileOutputStream': FileOutputStream,
    'kotlin.io.ByteStreamsKt': {
      copyTo(input, output, bufferSize) {
        assert.equal(bufferSize, 8192);
        const bytes = files.get(input.path);
        put(output.path, bytes);
        return bytes.length;
      }
    },
    'android.system.Os': { lstat(name) {
      assert.ok(files.has(name) || directories.has(name));
      return { st_mode: options.symlink && name === root + '/scripts/custom.js' ? 0o120000 : 0 };
    } },
    'android.system.OsConstants': { S_ISLNK: mode => mode === 0o120000 },
    'java.util.UUID': { randomUUID: () => 'fixture-install' },
    'java.net.URL': Url,
    'java.io.BufferedInputStream': BufferedInputStream,
    'java.util.zip.ZipInputStream': ZipInputStream,
    'java.nio.channels.Channels': { newChannel: input => input },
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
        async write(name, content) {
          if (options.manifestFailure) return { successful: false, details: 'disk full' };
          put(name, content);
          return { successful: true };
        }
      }
    },
    complete(value) { finish({ value: JSON.parse(JSON.stringify(value)), files, downloads }); }
  });
  vm.runInContext(source, sandbox, { filename: 'install_or_update.js' });
  return complete;
}

function originalIsIntact(result) {
  assert.equal(result.value.success, false);
  assert.equal(result.files.get(root + '/SKILL.md').toString(), 'previous-skill');
  assert.equal(result.files.get(root + '/' + docsRelative + '/obsolete.md').toString(), 'old docs');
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
  assert.equal(manifest.documentation_revision, docsRevision);
  assert.equal(manifest.example_revision, examplesRevision);
  assert.equal(result.files.get(root + '/' + docsRelative + '/README.md').length, 0);
  assert.deepEqual(result.downloads, [docsArchiveUrl, examplesArchiveUrl]);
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
test('示例 ZIP 返回 HTTP 403 时报告来源，保留原技能', async () => {
  const result = await install({ downloadFailure: true });
  originalIsIntact(result);
  assert.ok(result.value.message.includes('HTTP 403: ' + examplesArchiveUrl));
  assert.deepEqual(result.downloads, [docsArchiveUrl, examplesArchiveUrl]);
});
test('拒绝缺少示例子树的快照', async () => {
  const result = await install({ missingSubtree: true });
  originalIsIntact(result);
  assert.match(result.value.message, /Invalid repository subtree/);
  assert.equal(result.downloads.length, 0);
});
test('ZIP 缺少 Git 树中的文件时不发布', async () => {
  const result = await install({ missingEntry: true });
  originalIsIntact(result);
  assert.match(result.value.message, /Incomplete archive.*index\.md/);
});
test('拒绝重复 ZIP 条目和 Git 树之外的路径', async () => {
  for (const options of [{ duplicateEntry: true }, { extraEntry: true }]) {
    const result = await install(options);
    originalIsIntact(result);
    assert.match(result.value.message, /Unexpected or duplicate archive entry/);
  }
});
test('ZIP 条目比 Git 树记录的大小更长时拒绝发布', async () => {
  const result = await install({ overlong: true });
  originalIsIntact(result);
  assert.match(result.value.message, /size mismatch/);
});
test('拒绝下载长度不完整的文件', async () => { const result = await install({ partial: true }); originalIsIntact(result); assert.match(result.value.message, /size mismatch/); });
test('拒绝长度相同但内容不一致的文件', async () => { const result = await install({ corrupt: true }); originalIsIntact(result); assert.match(result.value.message, /content mismatch/); });
test('安装清单写入失败时不发布', async () => { originalIsIntact(await install({ manifestFailure: true })); });
test('目录切换失败时恢复原目录并报告失败', async () => { originalIsIntact(await install({ failPublish: true })); });
test('保留用户文件时通过文件状态拒绝符号链接', async () => {
  const result = await install({ symlink: true });
  originalIsIntact(result);
  assert.match(result.value.message, /Symbolic link is not supported/);
  assert.equal(result.files.get(root + '/scripts/custom.js').toString(), 'custom script');
});
test('缺少同版本内置资产时明确失败', async () => { const result = await install({ missingAsset: true }); originalIsIntact(result); assert.equal(result.downloads.length, 0); });
