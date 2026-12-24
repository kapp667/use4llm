#!/usr/bin/env bash
# Prints the distinct values of one attribute variable over every state TLC reaches in a generated spec, in the
# states where the class has a live object.
# Usage: reachable.sh <tla2tools.jar> <out dir> <module> <variable> <class>
# Example: reachable.sh tla2tools.jar out ConstProbe Counter_n Counter
set -euo pipefail
if [ "$#" -ne 5 ]; then
	echo "usage: reachable.sh <tla2tools.jar> <out dir> <module> <variable> <class>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
out=$(cd "$2" && pwd)
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
cp "$out/$3.tla" "$out/$3.cfg" "$scratch/"
(cd "$scratch" && java -Djava.util.prefs.userRoot="$scratch" -Djava.io.tmpdir="$scratch" -cp "$jar" tlc2.TLC -nowarning -workers 1 -metadir meta -config "$3.cfg" -dump dot states.dot "$3" > tlc.log 2>&1) || {
	cat "$scratch/tlc.log" >&2
	exit 1
}
grep -v "$5 = {}" "$scratch/states.dot" | grep -o "$4 = ([A-Za-z_0-9]* :> [A-Za-z0-9]*)" | sed 's/.*:> //; s/)//' | sort -u | paste -sd, -
