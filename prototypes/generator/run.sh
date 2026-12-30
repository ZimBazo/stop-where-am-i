#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes
javac --release 17 -encoding UTF-8 -Xlint:all -Werror -d build/classes \
    ../../shared/src/main/java/swai/*.java src/swai/*.java
exec java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -cp build/classes swai.Main "$@"
