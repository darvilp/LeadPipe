#!/usr/bin/env python3
"""Verify release identity, native ABI, alignment and signer from the actual APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile
from xml.etree import ElementTree

parser = argparse.ArgumentParser()
parser.add_argument('apk', type=Path)
parser.add_argument('--sdk', type=Path, required=True)
parser.add_argument('--abi', default='arm64-v8a', choices=['arm64-v8a', 'armeabi-v7a', 'x86_64', 'x86'])
parser.add_argument('--output-json', type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
manifest = json.loads((root / 'release/source-manifest.json').read_text())
build_tools = args.sdk / 'build-tools' / manifest['build_tools']
def output(*command):
    return subprocess.check_output([str(arg) for arg in command], text=True)
def require(condition, message):
    if not condition:
        raise SystemExit(message)

badging = output(build_tools / 'aapt', 'dump', 'badging', args.apk)
package_line = next(line for line in badging.splitlines() if line.startswith('package:'))
attributes = dict(re.findall(r"(\w+)='([^']*)'", package_line))
abi_codes = {'armeabi-v7a': 1, 'x86': 2, 'x86_64': 3, 'arm64-v8a': 4}
version_code = manifest['base_version_code'] * 100 + abi_codes[args.abi]
require(attributes['name'] == manifest['application_id'], 'Unexpected application ID')
require(attributes['versionName'] == manifest['version_name'], 'Unexpected version name')
require(int(attributes['versionCode']) == version_code, 'Unexpected ABI version code')
require('application-debuggable' not in badging, 'Release APK is debuggable')
require("application-label:'LeadPipe'" in badging, 'Unexpected app label')
require("sdkVersion:'24'" in badging and "targetSdkVersion:'36'" in badging, 'Unexpected SDK range')
with zipfile.ZipFile(args.apk) as archive:
    native_abis = {name.split('/')[1] for name in archive.namelist()
                   if name.startswith('lib/') and name.endswith('.so')}
require(native_abis == {args.abi}, f'Unexpected native ABIs: {sorted(native_abis)}')
# Preferences load fragments by name. Check the class definitions after shrinking,
# since a debug test can open a screen that R8 removes from the signed APK.
fragment_attr = '{http://schemas.android.com/apk/res/android}fragment'
missing = {node.attrib[fragment_attr] for xml in (root / 'app/src/main/res/xml').glob('*.xml')
           for node in ElementTree.parse(xml).iter() if fragment_attr in node.attrib}
with subprocess.Popen([build_tools / 'dexdump', '-e', '-n', args.apk], stdout=subprocess.PIPE) as dex:
    for line in dex.stdout:
        if line.startswith(b'  Class descriptor'):
            descriptor = line.split(b"'")[1]
            missing.discard(descriptor[1:-1].decode().replace('/', '.'))
    require(dex.wait() == 0, 'Could not inspect APK class definitions')
require(not missing, f'Missing settings fragments in release APK: {sorted(missing)}')

subprocess.run([str(build_tools / 'zipalign'), '-c', '-P', '16', '4', str(args.apk)], check=True)
certificates = output(build_tools / 'apksigner', 'verify', '--verbose', '--print-certs', args.apk)
signers = re.findall(
    r'^(?:Signer #\d+|V\d+(?:\.\d+)? Signer(?: #\d+)?):? certificate SHA-256 digest: ([0-9a-f]{64})$',
    certificates, re.MULTILINE)
require(re.search(r'^Number of signers: 1$', certificates, re.MULTILINE) is not None
        and set(signers) == {manifest['signer_sha256']},
        'APK signer does not match the established all-features signer')
with args.apk.open('rb') as stream:
    apk_sha256 = hashlib.file_digest(stream, 'sha256').hexdigest()
record = {
    'apk': args.apk.name, 'sha256': apk_sha256,
    'application_id': attributes['name'], 'version_name': attributes['versionName'],
    'version_code': version_code, 'abi': args.abi, 'debuggable': False,
    'signer_sha256': signers[0], 'alignment_page_size_kb': 16,
}
if args.output_json:
    with args.output_json.open('x') as destination:
        json.dump(record, destination, indent=2)
        destination.write('\n')
print(json.dumps(record, indent=2))
