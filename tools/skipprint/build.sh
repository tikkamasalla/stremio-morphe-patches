#!/bin/sh
# Builds tools/skipprint/build/skipprint.jar. Needs a JDK, version 17 or newer, and nothing else.
set -e
cd "$(dirname "$0")/../.."
out=tools/skipprint/build
bin="${JAVA_HOME:+$JAVA_HOME/bin/}"
rm -rf tools/skipprint/build
mkdir -p "$out/classes"
"${bin}javac" --release 17 -encoding UTF-8 -nowarn -d "$out/classes" @tools/skipprint/sources.txt
"${bin}jar" --create --file "$out/skipprint.jar" --main-class io.skipprint.cli.Main -C "$out/classes" .
echo "built $out/skipprint.jar"
