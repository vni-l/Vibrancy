#!/bin/bash
set -eu
out=Temporario/b64/etapa3
libs="$HOME/.gradle/caches/modules-2/files-2.1"
stdlib=$(find "$libs/org.jetbrains.kotlin/kotlin-stdlib/2.2.10" -name 'kotlin-stdlib-2*.jar' | head -1)
coroutines=$(find "$libs/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.10.2" -name '*.jar' | head -1)
classes=app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
mkdir -p "$out/simulator"
cp="$out/simulator:$classes:$stdlib:$coroutines:$ANDROID_HOME/platforms/android-37.0/android.jar"
javac --release 17 -cp "$cp" -d "$out/simulator" $(find tests/b64/{saf,catalog} -name '*.java')
/usr/bin/time -f "SAF RSS %M KiB elapsed %e" java -cp "$cp" Integration "$out" Temporario/b64/etapa1/corpus/25/attachments/p0.png
python3 -B tests/b64/catalog_check.py "$cp" "$@"
