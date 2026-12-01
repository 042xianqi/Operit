"""从公开资源发行中复用未改归档，仅重打指定的沙箱脚本。"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

from builtin_packages import source_fingerprint, whitelist
from builtin_source_snapshot import create_snapshot, fingerprint
from distribution_catalog import load_catalog
from prepare_hub import ROOT, digest, package
from repositories.config import RESOURCE_REPOSITORY
from verify_hub_catalog import main as verify_catalog


def prepare(source_name: str, base_tag: str, work: Path) -> dict:
    if source_name not in whitelist() or Path(source_name).suffix != '.js' or Path(source_name).name != source_name:
        raise ValueError('独立脚本更新必须指定白名单中的沙箱 JavaScript 文件')
    if re.fullmatch(r'resources-v3-[0-9a-f]{20}', base_tag) is None:
        raise ValueError('必须显式指定已公开的 resources-v3 基线版本')
    source = ROOT / 'plugins/examples' / source_name
    if source.read_bytes() != (ROOT / 'app/src/main/assets/packages' / source_name).read_bytes():
        raise ValueError('内置脚本与示例脚本不一致')
    revision = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    tracked = subprocess.check_output(['git', 'show', revision + ':plugins/examples/' + source_name], cwd=ROOT)
    if tracked != source.read_bytes():
        raise ValueError('更新脚本必须来自本次已提交源码')

    work.mkdir(parents=True, exist_ok=True)
    base = work / 'base'
    assets = work / 'assets'
    base.mkdir()
    assets.mkdir()
    raw = subprocess.check_output([
        'gh', 'api', f'repos/{RESOURCE_REPOSITORY}/releases/tags/{base_tag}',
    ], text=True, timeout=60)
    release = json.loads(raw)
    if release['tag_name'] != base_tag or release['draft'] or release['prerelease']:
        raise ValueError('资源基线必须是已公开的正式资源发行')
    subprocess.run([
        'gh', 'release', 'download', base_tag, '--repo', RESOURCE_REPOSITORY, '--dir', str(base),
    ], check=True, timeout=600)
    for item in release['assets']:
        path = base / item['name']
        if path.name != item['name'] or item['state'] != 'uploaded':
            raise ValueError('基线附件路径或状态无效')
        if path.stat().st_size != item['size'] or 'sha256:' + digest(path) != item['digest']:
            raise ValueError('公开基线资源大小或摘要不一致：' + path.name)

    catalog = load_catalog(base)
    if catalog['releaseTag'] != base_tag:
        raise ValueError('基线目录与发行标签不一致')
    groups = copy.deepcopy(catalog['packs'])
    selected = [pack for pack in groups if pack.get('extension', {}).get('source') == source_name]
    if len(selected) != 1:
        raise ValueError('基线必须包含唯一的指定脚本')
    current = selected[0]
    entry = 'packages/' + source_name
    if len(current['files']) != 1 or current['files'][0]['path'] != entry:
        raise ValueError('基线沙箱脚本资源结构不符合预期')
    for pack in groups:
        if 'extension' in pack and pack['id'] != current['id']:
            if pack['extension']['sourceFingerprint'] != source_fingerprint(pack['extension']['source']):
                raise ValueError('指定脚本之外还有源码变化，不能独立更新：' + pack['id'])
    with zipfile.ZipFile(base / current['archive']['path']) as archive:
        if archive.read(entry) == source.read_bytes():
            raise ValueError('指定脚本的实际内容未改变，无须创建新的资源发行')

    extension = dict(current['extension'])
    extension['sourceFingerprint'] = source_fingerprint(source_name)
    updated = package(assets, current['id'], current['name'], [(entry, source)], current['loadOrder'], extension)
    for index, pack in enumerate(groups):
        if pack['id'] == current['id']:
            groups[index] = updated
        else:
            shutil.copyfile(base / pack['archive']['path'], assets / pack['archive']['path'])
        groups[index]['archive'].pop('url', None)
    version = hashlib.sha256(json.dumps(groups, sort_keys=True, ensure_ascii=False).encode()).hexdigest()[:20]
    tag = 'resources-v3-' + version
    for pack in groups:
        pack['archive']['url'] = f'https://github.com/{RESOURCE_REPOSITORY}/releases/download/{tag}/{pack["archive"]["path"]}'

    sources = [pack['extension']['source'] for pack in groups if 'extension' in pack]
    if sources != whitelist():
        raise ValueError('资源白名单与当前源码不一致')
    snapshot = create_snapshot(ROOT, sources, tag, revision)
    for pack in groups:
        if 'extension' in pack:
            extension = pack['extension']
            if extension['sourceFingerprint'] != fingerprint(dict(snapshot['files']), extension['source']):
                raise ValueError('资源指纹与已提交源码快照不一致：' + pack['id'])
    changed = [new['id'] for old, new in zip(catalog['packs'], groups, strict=True)
               if old['archive']['sha256'] != new['archive']['sha256']]
    if changed != [current['id']]:
        raise ValueError('发布范围超出指定脚本：' + repr(changed))
    with zipfile.ZipFile(assets / updated['archive']['path']) as archive:
        if set(archive.namelist()) != {entry, 'operit-resource.json'} or archive.read(entry) != source.read_bytes():
            raise ValueError('新脚本资源归档与源码不一致')

    header = {'schemaVersion': 1, 'releaseTag': tag}
    for name, packs in [('offline-packs.json', [pack for pack in groups if 'extension' not in pack]),
                        ('builtin-extensions.json', [pack for pack in groups if 'extension' in pack])]:
        (assets / name).write_text(json.dumps({**header, 'packs': packs}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    snapshot_path = work / 'offline-pack-sources.json'
    snapshot_path.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    sums = [digest(path) + '  ' + path.name for path in sorted(assets.glob('*.zip'))]
    sums.extend(digest(assets / name) + '  ' + name for name in ['offline-packs.json', 'builtin-extensions.json'])
    (assets / 'SHA256SUMS.txt').write_text('\n'.join(sums) + '\n', encoding='utf-8')
    for name in ['offline-packs.json', 'builtin-extensions.json']:
        shutil.copyfile(assets / name, ROOT / 'app/config' / name)
    shutil.copyfile(snapshot_path, ROOT / 'app/config/offline-pack-sources.json')
    verify_catalog(current_source=True)
    report = {'baseTag': base_tag, 'releaseTag': tag, 'sourceRevision': revision,
              'changedPacks': changed, 'unchangedPacks': len(groups) - 1,
              'assets': len(list(assets.iterdir())), 'published': False}
    (work / 'preparation.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False), flush=True)
    return report


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', required=True)
    parser.add_argument('--base-tag', required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    prepare(args.source, args.base_tag, args.work)
