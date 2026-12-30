#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/tests
javac --release 17 -encoding UTF-8 -Xlint:all -Werror -d build/tests \
    ../../shared/src/main/java/swai/*.java src/swai/*.java test/swai/*.java
for pass in 1 2; do
    java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -cp build/tests swai.Checks "${1:-256}" > "build/check-$pass.txt"
done
cmp build/check-1.txt build/check-2.txt
echo "Контрольные суммы и маршруты совпали в двух отдельных запусках."
