#!/usr/bin/env bash
# Run tla-lint.py on each fixture alone and compare with the folder it sits in.
# A fixture under pass/ must exit 0. A fixture under fail/ must exit 1 with a FAIL line.
# Exits 1 when a fixture gives another result, so a check that cannot fail is caught.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
fails=0
for mode in cfg log; do
	for f in "$here"/tla-lint-fixtures/$mode/*/*; do
		want="${f%/*}"; want="${want##*/}"
		out="$(python3 -I "$here/tla-lint.py" "$mode" "$f")"
		code=$?
		echo "== $mode ${f#"$here"/} (exit $code)"
		echo "$out"
		if { [ "$want" = pass ] && [ "$code" != 0 ]; } ||
			{ [ "$want" = fail ] && { [ "$code" != 1 ] || ! grep -q '^FAIL ' <<<"$out"; }; }; then
			echo "SELFTEST FAIL ${f#"$here"/}: wanted $want"
			fails=$((fails + 1))
		fi
	done
done
echo "tla-lint selftest: $fails unexpected result(s)"
[ "$fails" = 0 ]
