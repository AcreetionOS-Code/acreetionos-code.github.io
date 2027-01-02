#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export LD_LIBRARY_PATH=/data/data/com.termux/files/usr/tmp/libfix/root/data/data/com.termux/files/usr/lib
ANDROID=/data/data/com.termux/files/usr/tmp/sdk/android-36/android.jar
KS=/data/data/com.termux/files/home/.config/acreetion-webapps-signing/webapps.jks

rm -rf build
mkdir -p build/gen build/classes build/dex

aapt2 compile --dir res -o build/res.zip
aapt2 link -o build/base.apk -I "$ANDROID" --manifest AndroidManifest.xml \
    -R build/res.zip --java build/gen --auto-add-overlay

javac -source 8 -target 8 -bootclasspath "$ANDROID" -cp "libs/*" \
    -d build/classes $(find src build/gen -name '*.java')

jar cf build/classes.jar -C build/classes .

d8 --min-api 31 --lib "$ANDROID" --output build/dex \
    build/classes.jar \
    libs/NewPipeExtractor-v0.27.3.jar \
    libs/kotlin-stdlib.jar \
    libs/nanojson.jar \
    libs/jsoup.jar \
    libs/jsr305.jar \
    libs/protobuf-javalite.jar \
    libs/rhino.jar \
    libs/rhino-engine.jar > build/d8.log 2>&1

python3 - <<'PY'
import zipfile, os
entries = []
with zipfile.ZipFile('build/base.apk') as z:
    for info in z.infolist():
        entries.append((info.filename, z.read(info.filename), info.compress_type, info.date_time, info.external_attr))
entries.append(('classes.dex', open('build/dex/classes.dex', 'rb').read(), zipfile.ZIP_DEFLATED, (2027, 1, 1, 0, 0, 0), 0o644 << 16))
entries.append(('assets/cacert.pem', open('assets/cacert.pem', 'rb').read(), zipfile.ZIP_DEFLATED, (2027, 1, 1, 0, 0, 0), 0o644 << 16))
for fn in sorted(os.listdir('lib/arm64-v8a')):
    if fn.endswith('.so'):
        entries.append((f'lib/arm64-v8a/{fn}', open(os.path.join('lib/arm64-v8a', fn), 'rb').read(),
                        zipfile.ZIP_STORED, (2027, 1, 1, 0, 0, 0), 0o644 << 16))
with zipfile.ZipFile('build/unsigned.apk', 'w', allowZip64=True) as z:
    for name, data, method, dt, ext in entries:
        zi = zipfile.ZipInfo(name, dt)
        zi.compress_type = zipfile.ZIP_STORED if (name.startswith('lib/') or name == 'resources.arsc' or name.endswith('.png')) else method
        zi.external_attr = ext
        zi.create_system = 3
        z.writestr(zi, data)
PY

apksigner sign --ks "$KS" --ks-pass pass:acreetion --ks-key-alias webapps --key-pass pass:acreetion \
    --min-sdk-version 31 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --out build/AcreetionYouTube-2.1.apk build/unsigned.apk

apksigner verify --verbose --print-certs build/AcreetionYouTube-2.1.apk | head -20
ls -lh build/AcreetionYouTube-2.1.apk
