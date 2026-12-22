#!/bin/bash
set -eu
out=${PROBE_OUT:-Temporario/b64/etapa1/probe-build}
mkdir -p "$out"
sdk=$ANDROID_HOME/platforms/android-37.0/android.jar
tools=$ANDROID_HOME/build-tools/36.0.0
modules=$HOME/.gradle/caches/modules-2/files-2.1
classes=${LAB_CLASSES:-app/build/intermediates/built_in_kotlinc/lab/compileLabKotlin/classes}
stdlib=$(find "$modules/org.jetbrains.kotlin/kotlin-stdlib/2.2.10" -name 'kotlin-stdlib-2*.jar' | head -1)
coroutines=$(find "$modules/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.10.2" -name '*.jar' | head -1)
javac --release 8 -cp "$classes:$sdk:$stdlib:$coroutines" -d "$out" tests/b64/Baseline.java
"$tools/d8" --min-api 26 --lib "$sdk" --classpath "$stdlib" --classpath "$coroutines" --output "$out" "$out"/com/vibrancy/test/b64/*.class
"$tools/aapt2" link -o "$out/base.apk" --manifest tests/b64/AndroidManifest.xml -I "$sdk"
python3 -c 'import zipfile,sys; p=sys.argv[1]; zipfile.ZipFile(p+"/base.apk","a").write(p+"/classes.dex","classes.dex")' "$out"
"$tools/apksigner" sign --ks "${ANDROID_DEBUG_KEYSTORE:-$HOME/.config/.android/debug.keystore}" --ks-pass pass:android --out "$out/probe.apk" "$out/base.apk"
"$tools/apksigner" verify --print-certs "$out/probe.apk" | grep SHA-256
