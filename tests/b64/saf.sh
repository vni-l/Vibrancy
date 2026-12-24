#!/bin/bash
# Separate classpath. These doubles never enter the Android module.
set -eu
out=Temporario/b64/etapa2
stdlib=$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.2.10" -name 'kotlin-stdlib-2*.jar' | head -1)
classes=app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
mkdir -p "$out/simulator"
javac --release 17 -cp "$classes:$stdlib" -d "$out/simulator" $(find tests/b64/saf -name '*.java')
/usr/bin/time -f "JVM max RSS %M KiB, elapsed %e s" java -cp "$out/simulator:$classes:$stdlib:$ANDROID_HOME/platforms/android-37.0/android.jar" Integration "$out" "Temporario/b64/etapa1/corpus/25/attachments/p0.png"
