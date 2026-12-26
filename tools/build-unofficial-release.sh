#!/usr/bin/env bash
# Internal build backend. Use python3 tools/release.py for local and CI releases.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
release_root=$(pwd -P)
for signing_variable in KEY_PATH KEY_STORE_PASSWORD KEY_ALIAS KEY_PASSWORD; do
    if [[ -z ${!signing_variable:-} ]]; then
        echo "Missing required signing variable: $signing_variable" >&2
        exit 1
    fi
done
[[ -f "$KEY_PATH" ]] || { echo 'Signing keystore does not exist' >&2; exit 1; }
release_sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[[ -d "$release_sdk" ]] || { echo 'Set ANDROID_HOME to the Android SDK' >&2; exit 1; }
release_source=$(git rev-parse HEAD)
[[ -z $(git status --porcelain) ]] || { echo 'Client source must be clean' >&2; exit 1; }
[[ -z $(git -C ../PipePipeExtractor status --porcelain) ]] || { echo 'Extractor source must be clean' >&2; exit 1; }
python3 - <<'PY'
import hashlib, json, re, subprocess
from pathlib import Path
m = json.loads(Path('release/source-manifest.json').read_text())
actual = subprocess.check_output(['git', '-C', '../PipePipeExtractor', 'rev-parse', 'HEAD'], text=True).strip()
if actual != m['extractor_commit']:
    raise SystemExit('Extractor revision does not match release/source-manifest.json')
subprocess.run(['git', 'merge-base', '--is-ancestor', m['integration_commit'], 'HEAD'], check=True)
build = Path('app/build.gradle').read_text()
version = re.fullmatch(r'(\d+\.\d+\.\d+)\.\d+', m['version_name'])
upstream = re.match(r'v(\d+\.\d+\.\d+)(?=$|-)', m['upstream_release'])
if not version or not upstream or version[1] != upstream[1]:
    raise SystemExit('LeadPipe version must be the PipePipe base followed by a release counter')
bridge_tags = {'5.6.0.24': 'all-features/v5.6.0-unofficial.24'}
if m.get('legacy_release_tag') != bridge_tags.get(m['version_name']):
    raise SystemExit('The legacy release tag is required for the 5.6.0.24 bridge only')
if re.search(r'def appVersionName = "([^"]+)"', build)[1] != m['version_name']:
    raise SystemExit('Gradle version name does not match release manifest')
if int(re.search(r'def baseVersionCode = (\d+)', build)[1]) != m['base_version_code']:
    raise SystemExit('Gradle version code does not match release manifest')
source = Path('app/src/main/java/org/schabi/newpipe')
schema = re.search(r'version = DB_VER_(\d+)', (source / 'database/AppDatabase.java').read_text())[1]
if f'const val DATABASE = Migrations.DB_VER_{schema}\n' not in (source / 'LeadPipeChannels.kt').read_text():
    raise SystemExit('Update compatibility check must match AppDatabase')
if re.findall(r'^<!-- leadpipe-room: (\d+) -->$', Path('release/RELEASE_NOTES.md').read_text(), re.M) != [schema]:
    raise SystemExit('Release notes must include exactly one matching leadpipe-room marker')
wrapper = Path('gradle/wrapper/gradle-wrapper.properties').read_text()
if f"gradle-{m['gradle_version']}-" not in wrapper:
    raise SystemExit('Gradle wrapper does not match release manifest')
with open('ffmpeg/ffmpeg-kit.aar', 'rb') as stream:
    if hashlib.file_digest(stream, 'sha256').hexdigest() != m['ffmpeg_aar_sha256']:
        raise SystemExit('FFmpeg AAR does not match pinned source hash')
PY
if [[ ${1:-} == --check ]]; then
    echo 'Release preflight passed: clean client/extractor, pinned source, versions and FFmpeg.'
    exit 0
fi
./gradlew :app:testDebugUnitTest :app:assembleRelease :app:lintRelease \
    --max-workers="${UNOFFICIAL_MAX_WORKERS:-2}" --console=plain \
    --no-configuration-cache -Pkotlin.compiler.execution.strategy=in-process \
    -Dorg.gradle.jvmargs='-Xmx4096m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8'
python3 tools/check-release-lint.py app/build/reports/lint-results-release.xml
[[ "$release_source" == $(git rev-parse HEAD) && -z $(git status --porcelain) ]] || {
    echo 'Client source changed during build' >&2; exit 1;
}
release_extractor=$(python3 -c 'import json; print(json.load(open("release/source-manifest.json"))["extractor_commit"])')
[[ -z $(git -C ../PipePipeExtractor status --porcelain) && "$release_extractor" == $(git -C ../PipePipeExtractor rev-parse HEAD) ]] || {
    echo 'Extractor source changed during build' >&2; exit 1;
}
read -r release_version release_asset_prefix release_asset_version < <(python3 - <<'PY'
import json

manifest = json.load(open('release/source-manifest.json'))
version = manifest['version_name']
legacy_tag = manifest.get('legacy_release_tag')
if legacy_tag:
    print(version, 'PipePipe-all-features', legacy_tag.removeprefix('all-features/v'))
else:
    print(version, 'LeadPipe', version)
PY
)
release_timestamp=$(date -u +%Y%m%dT%H%M%SZ)
release_short=${release_source:0:9}
release_output_parent=${1:-"$release_root/build/unofficial"}
mkdir -p "$release_output_parent"
release_output="$release_output_parent/$release_version-$release_short-$release_timestamp"
mkdir "$release_output"
for release_abi in armeabi-v7a arm64-v8a x86 x86_64; do
    release_apk_name="$release_asset_prefix-$release_asset_version-$release_short-$release_timestamp-$release_abi.apk"
    release_apk="$release_output/$release_apk_name"
    cp "app/build/outputs/apk/release/LeadPipe_$release_version-$release_abi-release.apk" "$release_apk"
    python3 tools/verify-unofficial-apk.py "$release_apk" --sdk "$release_sdk" \
        --abi "$release_abi" \
        --output-json "$release_output/apk-manifest-$release_abi.json"
done
cp release/source-manifest.json "$release_output/source-manifest.json"
cp release/RELEASE_NOTES.md "$release_output/RELEASE_NOTES.md"
python3 - "$release_output" "$release_source" <<'PY'
import hashlib, json, sys
from pathlib import Path
out = Path(sys.argv[1])
p = out / 'source-manifest.json'
m = json.loads(p.read_text())
m['client_commit'] = sys.argv[2]
p.write_text(json.dumps(m, indent=2) + '\n')
with (out / 'SHA256SUMS').open('x') as sums:
    for file in sorted(out.iterdir()):
        if file.name == 'SHA256SUMS':
            continue
        with file.open('rb') as stream:
            sums.write(hashlib.file_digest(stream, 'sha256').hexdigest() + '  ' + file.name + '\n')
PY
printf 'Verified candidate: %s\n' "$release_output"
