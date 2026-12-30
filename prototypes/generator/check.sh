#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/tests
javac --release 17 -encoding UTF-8 -Xlint:all -Werror -d build/tests \
    ../../shared/src/main/java/swai/*.java src/swai/*.java test/swai/*.java
reports=$(mktemp -d build/check.XXXXXX)
trap 'rm -f "$reports/1.txt" "$reports/2.txt" && rmdir "$reports"' EXIT
for pass in 1 2; do
    java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -cp build/tests swai.Checks "${1:-256}" > "$reports/$pass.txt"
done
if ! cmp "$reports/1.txt" "$reports/2.txt"; then
    trap - EXIT
    echo "Данные для сравнения сохранены в $PWD/$reports" >&2
    exit 1
fi
echo "Контрольные суммы и маршруты совпали в двух отдельных запусках."
