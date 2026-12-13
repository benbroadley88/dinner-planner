#!/bin/bash
# Builds DinnerPlanner.apk from ../index.html. Needs: aapt, dalvik-exchange, zipalign, apksigner, android-sdk-platform-23, a JDK.
set -euo pipefail
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build gen obj && mkdir -p build gen obj assets
# Page copy for the app: use the native clipboard bridge when present.
python3 - <<'PY'
s=open('../index.html').read()
s=s.replace("const done=()=>toast('Copied');","const done=()=>toast('Copied');\n  if(window.Android){Android.copy(t);return done()}")
s=s.replace("if($('bakGo').dataset.m==='copy'){const t=$('bakTx').value;","if($('bakGo').dataset.m==='copy'){const t=$('bakTx').value;if(window.Android){Android.copy(t);return toast('Copied')}")
assert s.count('window.Android')==2
open('assets/index.html','w').write(s)
PY
aapt package -f -m -0 arsc -M AndroidManifest.xml -S res -A assets -I $JAR -J gen -F build/unsigned.apk
javac -nowarn --release 8 -classpath $JAR -d obj $(find src gen -name '*.java') 2>&1 | grep -v -e '^warning' -e 'Picked up' || true
dalvik-exchange --dex --output=build/classes.dex obj
(cd build && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -p -f 4 build/unsigned.apk build/aligned.apk
[ -f release.keystore ] || keytool -genkeypair -keystore release.keystore -alias dinners -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass dinnerplanner -keypass dinnerplanner -dname "CN=Dinner Planner" 2>&1 | grep -v 'Picked up' || true
apksigner sign --ks release.keystore --ks-key-alias dinners --ks-pass pass:dinnerplanner --key-pass pass:dinnerplanner --out ../DinnerPlanner.apk build/aligned.apk
apksigner verify --print-certs ../DinnerPlanner.apk | head -2
ls -la ../DinnerPlanner.apk
