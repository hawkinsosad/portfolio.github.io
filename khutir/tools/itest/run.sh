#!/bin/bash
# Перевірка плагіна на справжньому Paper. Потрібна папка сервера з paper.jar і прийнятою EULA.
# Використання: tools/itest/run.sh <папка сервера> [частина назви тесту або regex]
set -e
export LC_ALL=C.UTF-8
HERE=$(cd "$(dirname "$0")" && pwd); SRV=$(cd "$1" && pwd); JH=${KHUTIR_JDK:-/usr/lib/jvm/java-25-openjdk-amd64}   # потрібен JDK 25
OUT=$(mktemp -d); CP="$(ls "$SRV"/versions/*/paper-*.jar):$HERE/../../target/classes:$(find "$SRV/libraries" -name '*.jar' | tr '\n' ':')"
"$JH/bin/javac" -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" "$HERE"/src/ua/khutir/itest/*.java
cp "$HERE/plugin.yml" "$OUT/"
"$JH/bin/jar" cf "$SRV/plugins/KhutirITest.jar" -C "$OUT" .
cp "$HERE"/../../target/Khutir-*.jar "$SRV/plugins/"
rm -rf "$SRV"/itest "$SRV"/world/dimensions/minecraft/itest "$SRV"/itest_villages "$SRV"/world/dimensions/minecraft/itest_villages "$SRV/plugins/Khutir" "$SRV/itest-report.txt"
cd "$SRV"; "$JH/bin/java" -Xmx4G -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 "-Ditest.only=$2" -jar paper.jar --nogui > itest.log 2>&1 < /dev/null || true
cat itest-report.txt
