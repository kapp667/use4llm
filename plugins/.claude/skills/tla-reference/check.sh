#!/usr/bin/env bash
# Run every example of the tla-reference playbooks on the pinned tla2tools.jar.
# Usage: check.sh [examples dir]   (needs $TLA2TOOLS)
# An example is <name>.tla, with an optional <name>.cfg, and <name>.expect: one fixed string per
# line that the tool output must contain. A first line "# tool: sany|tlc|pcal+tlc" picks the tool
# (default tlc). pcal+tlc translates the PlusCal algorithm first, then runs TLC.
# Prints PASS or FAIL per example, then ALL EXAMPLES PASS or SOME EXAMPLES FAIL.
set -u
: "${TLA2TOOLS:?set TLA2TOOLS to the pinned tla2tools.jar}"
here="$(cd "$(dirname "$0")" && pwd)"
dir="${1:-$here/examples}"
fail=0
for expect in $(find "$dir" -name '*.expect' | sort); do
	name="$(basename "$expect" .expect)"; src="$(dirname "$expect")"
	work="$(mktemp -d)"; cp "$src/$name".* "$work/"
	tool="$(sed -n '1s/^# tool: *//p' "$expect")"; tool="${tool:-tlc}"
	(
		cd "$work" || exit 1
		case "$tool" in
			sany) java -cp "$TLA2TOOLS" tla2sany.SANY "$name.tla" ;;
			pcal+tlc) java -cp "$TLA2TOOLS" pcal.trans -nocfg "$name.tla" &&
				java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -cleanup "$name" ;;
			*) java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -cleanup "$name" ;;
		esac
	) > "$work/out.txt" 2>&1
	ok=1
	while IFS= read -r line; do
		case "$line" in ''|'# tool:'*) continue ;; esac
		grep -qF -- "$line" "$work/out.txt" || { ok=0; echo "  missing in $name: $line"; }
	done < "$expect"
	if [ "$ok" = 1 ]; then echo "PASS ${src#$dir/}/$name"; else echo "FAIL ${src#$dir/}/$name"; fail=1; fi
	rm -rf "$work"
done
[ "$fail" = 0 ] && echo "ALL EXAMPLES PASS" || { echo "SOME EXAMPLES FAIL"; exit 1; }
