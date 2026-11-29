#!/usr/bin/env bash
# Prove that drive.sh sees a wrong answer: every journey must PASS, and a control must FAIL.
# Usage: prove.sh <evidence root>
# The control is the label journey with one expected value changed ("-> 7" to "-> 8"). If the control
# passes, no PASS from drive.sh counts. Prints ALL PASS or SOME FAIL and exits 0 only on ALL PASS.
set -uo pipefail

[ "$#" -eq 1 ] || { sed -n '2,5p' "$0" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mkdir -p "$1"; out="$(cd "$1" && pwd)"
fail=0
for j in "$here"/../journeys/*/; do
	name="$(basename "$j")"
	if "$here/drive.sh" "$j" "$out/$name" >/dev/null 2>&1; then echo "PASS $name"; else echo "FAIL $name ($out/$name/diff.txt)"; fail=1; fi
done
ctl="$(mktemp -d)"
cp "$here"/../journeys/label/* "$ctl/"
sed -i '0,/^-> 7 : Integer$/s//-> 8 : Integer/' "$ctl/expected.txt"
if "$here/drive.sh" "$ctl" "$out/control-wrong-value" >/dev/null 2>&1; then
	echo "FAIL control-wrong-value passed; drive.sh does not compare values"; fail=1
else
	echo "PASS control-wrong-value (FAIL as required)"
fi
rm -rf "$ctl"
if [ "$fail" -eq 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
exit "$fail"
