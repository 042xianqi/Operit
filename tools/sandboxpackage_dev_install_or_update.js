'use strict';

const SandboxPackageDevInstallerState = { logs: [], stagingRoot: null };

const SandboxPackageDevInstaller = (function () {
  const SKILL_NAME = 'SandboxPackage_DEV';
  const OPERIT_ROOT = '/sdcard/Download/Operit';
  const SKILL_ROOT = `${OPERIT_ROOT}/skills/${SKILL_NAME}`;
  const DOCS_RELATIVE = 'references/toolpkg_developer_documentation';
  const EXAMPLES_RELATIVE = 'examples/packages';
  const ASSET_ROOT = 'sandboxpackage-dev';
  const File = Java.type('java.io.File');
  const FileInputStream = Java.type('java.io.FileInputStream');
  const FileOutputStream = Java.type('java.io.FileOutputStream');
  const ByteStreams = Java.type('kotlin.io.ByteStreamsKt');
  const Os = Java.type('android.system.Os');
  const OsConstants = Java.type('android.system.OsConstants');
  const Url = Java.type('java.net.URL');
  const BufferedInputStream = Java.type('java.io.BufferedInputStream');
  const ZipInputStream = Java.type('java.util.zip.ZipInputStream');
  const Channels = Java.type('java.nio.channels.Channels');
  const InstallerFiles = Java.type('com.ai.assistance.operit.util.SandboxPackageInstallerFiles');
  const AssetCopyUtils = Java.type('com.ai.assistance.operit.util.AssetCopyUtils');
  const context = Java.getApplicationContext();

  function logStep(message) {
    SandboxPackageDevInstallerState.logs.push(message);
    console.log(message);
  }

  function ensureDirectory(directory) {
    if (!directory.exists() && !directory.mkdirs()) throw new Error(`Cannot create directory: ${directory}`);
    if (!directory.isDirectory()) throw new Error(`Not a directory: ${directory}`);
  }

  function relativePath(path) {
    if (typeof path !== 'string' || path.includes('\\') || path.includes('\0') ||
        path.split('/').some(part => part === '' || part === '.' || part === '..')) {
      throw new Error(`Invalid repository path: ${path}`);
    }
    return path;
  }

  function copyFile(source, target) {
    ensureDirectory(target.getParentFile());
    const input = new FileInputStream(source);
    try {
      const output = new FileOutputStream(target);
      try { ByteStreams.copyTo(input, output, 8192); } finally { output.close(); }
    } finally {
      input.close();
    }
  }

  // 仅替换安装器管理的资料，保留技能目录中的自定义脚本与其他文件。
  function copyExisting(directory, output, prefix = '') {
    const children = directory.listFiles();
    if (children === null) throw new Error(`Cannot list directory: ${directory}`);
    const managed = ['types', DOCS_RELATIVE, EXAMPLES_RELATIVE, 'SKILL.md',
      'scripts/install_or_update.js', 'install-manifest.json',
      'references/SCRIPT_DEV_GUIDE.md', 'references/TOOLPKG_FORMAT_GUIDE.md'];
    for (let index = 0; index < children.length; index += 1) {
      const source = children[index];
      const name = prefix + String(source.getName());
      if (managed.includes(name)) continue;
      // Path 实现了 Iterable，过桥转换时会递归展开。直接读取文件自身的模式。
      if (OsConstants.S_ISLNK(Os.lstat(source.getAbsolutePath()).st_mode)) {
        throw new Error(`Symbolic link is not supported: ${source}`);
      }
      const target = new File(output, String(source.getName()));
      if (source.isDirectory()) {
        ensureDirectory(target);
        copyExisting(source, target, name + '/');
      } else if (source.isFile()) copyFile(source, target);
      else throw new Error(`Not a regular file: ${source}`);
    }
  }

  function collectFiles(directory, prefix = '') {
    const children = directory.listFiles();
    if (children === null) throw new Error(`Cannot list directory: ${directory}`);
    const result = [];
    for (let index = 0; index < children.length; index += 1) {
      const child = children[index];
      const name = prefix + String(child.getName());
      if (child.isDirectory()) result.push(...collectFiles(child, name + '/'));
      else if (child.isFile()) result.push(name);
      else throw new Error(`Not a regular file: ${child}`);
    }
    return result.sort();
  }

  async function requestJson(url) {
    const response = await Tools.Net.http({
      url, method: 'GET', headers: {
        Accept: 'application/vnd.github+json',
        'User-Agent': 'Operit-SandboxPackage-Installer',
        'X-GitHub-Api-Version': '2022-11-28'
      }
    });
    if (response.statusCode !== 200) {
      throw new Error(`HTTP ${response.statusCode}: ${url}: ${response.content.slice(0, 300)}`);
    }
    return JSON.parse(response.content);
  }

  // 先固定提交，再读取完整树，文件内容不能混用更新中的 main 和 CDN 缓存。
  async function repositorySnapshot(repository, prefix, destination) {
    const api = `https://api.github.com/repos/${repository}`;
    const branch = await requestJson(`${api}/branches/main`);
    const revision = branch.commit.sha;
    if (!/^[0-9a-f]{40}$/.test(revision)) throw new Error(`Invalid repository revision: ${repository}`);
    const tree = await requestJson(`${api}/git/trees/${revision}?recursive=1`);
    if (tree.truncated !== false || !Array.isArray(tree.tree)) {
      throw new Error(`Incomplete repository tree: ${repository}`);
    }
    // 示例 ZIP 使用固定提交解析出的子树，避免下载整个应用仓库。
    let archiveRef = revision;
    if (prefix) {
      const subtree = tree.tree.find(entry => entry.path === prefix.slice(0, -1));
      if (!subtree || subtree.type !== 'tree' || subtree.mode !== '040000' || !/^[0-9a-f]{40}$/.test(subtree.sha)) {
        throw new Error(`Invalid repository subtree: ${repository}/${prefix}`);
      }
      archiveRef = subtree.sha;
    }
    const seen = new Set();
    const files = [];
    for (const entry of tree.tree) {
      if (!entry.path.startsWith(prefix) || entry.type === 'tree') continue;
      if (entry.type !== 'blob' || !['100644', '100755'].includes(entry.mode) ||
          !Number.isSafeInteger(entry.size) || entry.size < 0 || !/^[0-9a-f]{40}$/.test(entry.sha)) {
        throw new Error(`Unsupported repository file: ${repository}/${entry.path}`);
      }
      const path = relativePath(entry.path.slice(prefix.length));
      const key = path.toLowerCase();
      if (seen.has(key)) throw new Error(`Duplicate repository path: ${path}`);
      seen.add(key);
      files.push({ path, size: entry.size, sha: entry.sha, destination: `${destination}/${path}` });
    }
    if (files.length === 0) throw new Error(`Empty repository snapshot: ${repository}/${prefix}`);
    return { repository, revision, archiveRef, files };
  }

  function extractVerifiedFile(archive, source, item) {
    const target = new File(item.destination);
    ensureDirectory(target.getParentFile());
    const output = new FileOutputStream(target);
    try {
      // 只写入 Git 树记录的长度，并读取到条目末尾以触发 ZIP 校验。
      const channel = output.getChannel();
      let copied = 0;
      while (copied < item.size) {
        const count = channel.transferFrom(source, copied, item.size - copied);
        if (count === 0) break;
        copied += count;
      }
      if (archive.read() !== -1) throw new Error(`Downloaded size mismatch: ${item.path}`);
    } finally {
      output.close();
    }
    InstallerFiles.verifyGitBlob(item.destination, item.size, item.sha);
  }

  function downloadSnapshot(snapshot) {
    const url = `https://codeload.github.com/${snapshot.repository}/zip/${snapshot.archiveRef}`;
    const archiveRoot = `${snapshot.repository.split('/')[1]}-${snapshot.archiveRef}/`;
    const remaining = new Map(snapshot.files.map(item => [archiveRoot + item.path, item]));
    const connection = new Url(url).openConnection();
    try {
      connection.setRequestMethod('GET');
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(30000);
      connection.setInstanceFollowRedirects(false);
      logStep(`Downloading archive -> ${snapshot.repository}@${snapshot.archiveRef}`);
      const status = connection.getResponseCode();
      if (status !== 200) throw new Error(`HTTP ${status}: ${url}`);
      const archive = new ZipInputStream(new BufferedInputStream(connection.getInputStream()));
      try {
        const source = Channels.newChannel(archive);
        for (let entry = archive.getNextEntry(); entry !== null; entry = archive.getNextEntry()) {
          if (entry.isDirectory()) continue;
          const name = String(entry.getName());
          const item = remaining.get(name);
          if (!item) throw new Error(`Unexpected or duplicate archive entry: ${name}`);
          extractVerifiedFile(archive, source, item);
          remaining.delete(name);
        }
        if (remaining.size !== 0) {
          const first = remaining.values().next().value;
          throw new Error(`Incomplete archive: ${snapshot.repository}: missing ${first.path} (${remaining.size} files)`);
        }
      } finally {
        archive.close();
      }
      return snapshot.files.length;
    } finally {
      connection.disconnect();
    }
  }

  function publish(stage, root, backup) {
    ensureDirectory(root.getParentFile());
    let previous = false;
    if (root.exists()) {
      ensureDirectory(backup.getParentFile());
      if (!root.renameTo(backup)) throw new Error(`Cannot preserve current skill: ${root}`);
      previous = true;
    }
    if (!stage.renameTo(root)) {
      // 切换失败恢复原目录并报告失败，不能把资料缺失伪装成安装成功。
      if (previous && !backup.renameTo(root)) throw new Error(`Cannot publish skill or restore original; original is at ${backup}`);
      throw new Error(`Cannot publish verified skill: ${stage}`);
    }
    return previous ? String(backup.getAbsolutePath()) : null;
  }

  async function run() {
    const id = String(Java.type('java.util.UUID').randomUUID().toString());
    const root = new File(SKILL_ROOT);
    const stage = new File(`${OPERIT_ROOT}/.skill-install/${SKILL_NAME}/${id}`);
    const backup = new File(`${OPERIT_ROOT}/.skill-backups/${SKILL_NAME}/${id}`);
    const stagePath = String(stage.getAbsolutePath());
    SandboxPackageDevInstallerState.stagingRoot = stagePath;
    ensureDirectory(stage);
    logStep(`Preparing complete skill -> ${stage}`);
    AssetCopyUtils.INSTANCE.copyAssetToFile(context, `${ASSET_ROOT}/SKILL.md`, new File(stage, 'SKILL.md'), true);
    AssetCopyUtils.INSTANCE.copyAssetToFile(context, `${ASSET_ROOT}/scripts/install_or_update.js`, new File(stage, 'scripts/install_or_update.js'), true);
    AssetCopyUtils.INSTANCE.copyAssetDirRecursive(context, `${ASSET_ROOT}/types`, new File(stage, 'types'), true);
    const types = collectFiles(new File(stage, 'types'));
    if (!types.includes('index.d.ts') || !types.every(path => path.endsWith('.d.ts'))) throw new Error('Incomplete bundled type declarations');

    const docs = await repositorySnapshot('3316891527/OperitAI-Toolpkg-Dev-Docs', '', `${stagePath}/${DOCS_RELATIVE}`);
    if (!docs.files.some(file => file.path === 'index.md')) throw new Error('Documentation entry index.md is missing');
    const examples = await repositorySnapshot('3316891527/Operit', 'app/src/main/assets/packages/', `${stagePath}/${EXAMPLES_RELATIVE}`);
    const verified = downloadSnapshot(docs) + downloadSnapshot(examples);
    // 下载完成后才复制自定义文件，避免把整个下载期间的修改留在旧快照中。
    if (root.exists()) copyExisting(root, stage);
    const manifest = {
      skill_name: SKILL_NAME,
      installation_verified: true,
      installed_at: new Date().toISOString(),
      documentation_repository: docs.repository,
      documentation_revision: docs.revision,
      documentation_count: docs.files.length,
      documentation_verified_count: docs.files.length,
      documentation_files: docs.files.map(({ path, size, sha }) => ({ path, size, sha })),
      example_repository: examples.repository,
      example_revision: examples.revision,
      builtin_example_files: examples.files.map(({ path, size, sha }) => ({ path, size, sha })),
      type_files: types
    };
    const write = await Tools.Files.write(`${stagePath}/install-manifest.json`, JSON.stringify(manifest, null, 2), false, 'android');
    if (write.successful !== true) throw new Error(`Cannot write installation manifest: ${write.details}`);
    const previousRoot = publish(stage, root, backup);
    logStep(`Installed and verified ${docs.files.length} documentation files, ${types.length} type files, ${examples.files.length} examples`);
    return {
      success: true,
      message: `${SKILL_NAME} installed or updated successfully.`,
      data: {
        ...manifest,
        skill_root: SKILL_ROOT,
        references_dir: `${SKILL_ROOT}/references`,
        types_dir: `${SKILL_ROOT}/types`,
        docs_dir: `${SKILL_ROOT}/${DOCS_RELATIVE}`,
        scripts_dir: `${SKILL_ROOT}/scripts`,
        examples_dir: `${SKILL_ROOT}/examples`,
        examples_packages_dir: `${SKILL_ROOT}/${EXAMPLES_RELATIVE}`,
        manifest_path: `${SKILL_ROOT}/install-manifest.json`,
        backup_root: previousRoot,
        downloaded_count: verified,
        type_count: types.length,
        builtin_example_count: examples.files.length,
        logs: SandboxPackageDevInstallerState.logs
      }
    };
  }

  return { run };
})();

SandboxPackageDevInstaller.run().then(complete).catch(error => {
  console.error(error);
  complete({ success: false, message: String(error), data: {
    skill_name: 'SandboxPackage_DEV',
    staging_root: SandboxPackageDevInstallerState.stagingRoot,
    logs: SandboxPackageDevInstallerState.logs
  } });
});
