#!/usr/bin/env bash
# Builds a private USE home whose lib/plugins holds only the given plugin jar.
# Usage: use-home.sh <USE home> <plugin jar> <dir>
# <dir> is emptied first. The other entries of the USE home are symlinked, so the source stays untouched.
set -euo pipefail
if [ "$#" -ne 3 ]; then
	echo "usage: use-home.sh <USE home> <plugin jar> <dir>" >&2
	exit 2
fi
src=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
dst=$3
rm -rf "$dst"
mkdir -p "$dst/lib/plugins"
for p in "$src"/*; do
	[ "$(basename "$p")" = lib ] || ln -s "$p" "$dst/"
done
for p in "$src"/lib/*; do
	[ "$(basename "$p")" = plugins ] || ln -s "$p" "$dst/lib/"
done
cp "$jar" "$dst/lib/plugins/TlaPlugin.jar"
