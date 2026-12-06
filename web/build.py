"""Build the installable web client using the Android release and translation sources."""
from android_theme import android_css
import hashlib
import json
import os
import re
import shutil
import xml.etree.ElementTree as ET
from pathlib import Path

WEB = Path(__file__).resolve().parent
ROOT = WEB.parent
SRC = WEB / 'src'
OUT = WEB / 'dist'
ANDROID = ROOT / 'app/src/main'
version = re.search(r'versionName\s*=\s*"([^"]+)"', (ROOT / 'app/build.gradle.kts').read_text())[1]
schema = re.search(r'const val CURRENT_SCHEMA_VERSION = (\d+)', (ANDROID / 'java/com/zero/todo/data/backup/ZeroBackupManager.kt').read_text())[1]
if version != (WEB / 'android-baseline').read_text().strip():
    raise SystemExit('Review the Android changes, port the shared behavior and update web/android-baseline.')
if f'export const SCHEMA = {schema};' not in (SRC / 'model.mjs').read_text():
    raise SystemExit('Update the browser backup reader and compatibility tests for the new Android schema.')
catalog = {}
for locale in ['en', 'zh', 'ja', 'ko']:
    directory = 'values' if locale == 'en' else f'values-{locale}'
    xml = ET.parse(ANDROID / 'res' / directory / 'strings.xml')
    catalog[locale] = {item.attrib['name']: ''.join(item.itertext()).replace("\\'", "'").replace('\\"', '"').replace('\\n', '\n') for item in xml.findall('string')}
    if set(catalog[locale]) != set(catalog['en']):
        raise ValueError(f'Incomplete locale {locale}')
    for key, value in catalog[locale].items():
        pattern = r'%\d+\$[\d.]*[dfs]'
        if sorted(re.findall(pattern,value)) != sorted(re.findall(pattern,catalog['en'][key])):
            raise ValueError(f'{locale}: {key} placeholders differ')
dictionary = 'export const version=' + json.dumps(version) + ';\nexport const catalog=' + json.dumps(catalog,ensure_ascii=False,separators=(',',':')) + ';\n'
theme_css = android_css(ANDROID / 'java/com/zero/todo/core/designsystem')
digest = hashlib.sha256(dictionary.encode())
public = dict(line.split('=', 1) for line in (ROOT / 'cloud/supabase.properties').read_text().splitlines() if line and not line.startswith('#'))
url, key = [os.environ.get(name) or public[name] for name in ('SUPABASE_URL', 'SUPABASE_PUBLISHABLE_KEY')]
if (url or key) and (not re.fullmatch(r'https://[a-z0-9-]+\.supabase\.co', url) or not re.fullmatch(r'sb_publishable_[A-Za-z0-9_-]+', key)):
    raise SystemExit('Use a hosted Supabase URL and a publishable key.')
cloud_config = 'export const cloudConfig=' + json.dumps({'url':url, 'key':key, 'vapidPublicKey':os.environ.get('VAPID_PUBLIC_KEY', '')}) + ';\n'
digest.update(cloud_config.encode())
digest.update(theme_css.encode())
for path in sorted(SRC.rglob('*')):
    if path.is_file():
        digest.update(path.relative_to(SRC).as_posix().encode())
        digest.update(path.read_bytes())
boundary = ANDROID / 'res/raw/atlas_mainland_boundary.json'
digest.update(boundary.read_bytes())
hash_id = digest.hexdigest()[:16]
asset_path = '/assets/' + hash_id
if OUT.exists():
    shutil.rmtree(OUT)
assets = OUT / asset_path.lstrip('/')
assets.mkdir(parents=True)
for path in [*SRC.glob('*.mjs'), *SRC.glob('*.css')]:
    shutil.copyfile(path, assets / path.name)
(assets / 'strings.mjs').write_text(dictionary)
(assets / 'cloud-config.mjs').write_text(cloud_config)
(assets / 'android.css').write_text(theme_css)
shutil.copytree(SRC / 'art', OUT / 'art')
shutil.copyfile(boundary, OUT / boundary.name)
shutil.copyfile(SRC / 'map-frame.html', OUT / 'map-frame.html')
shutil.copyfile(SRC / 'manifest.webmanifest', OUT / 'manifest.webmanifest')
(OUT / 'index.html').write_text((SRC/'index.html').read_text().replace('@@ASSETS@@',asset_path))
(OUT / 'login').mkdir()
shutil.copyfile(OUT / 'index.html', OUT / 'login/index.html')
files = ['/'] + ['/' + path.relative_to(OUT).as_posix() for path in sorted(OUT.rglob('*')) if path.is_file() and path.name != 'index.html']
(OUT / 'sw.js').write_text((SRC / 'sw.js').read_text().replace('@@FILES@@',json.dumps(files)).replace('@@HASH@@',hash_id))
# The update check must reach the deployment even when the page is controlled by an older worker.
(OUT / 'web-release.json').write_text(json.dumps({'entry': asset_path + '/entry.mjs'}))
print(f'ZERO2DO · Android {version} · backup v{schema} · {len(files)} offline assets · {hash_id}')
