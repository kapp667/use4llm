#!/usr/bin/env bash
# Plant routes 1, 5 and 8 of the guard unit in copies of the plugin, run the gate on each copy, and check that the
# gate fails at the expected step with the lines that name the rule and the class. Public journey: planted-routes.md.
# Usage: planted-routes.sh <USE home> <tla2tools.jar> <work dir>
# Prints PASS or FAIL for each route. Exits 1 when a route is not refused as expected.
set -uo pipefail
[ "$#" -eq 3 ] || { sed -n '4p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
home=$(cd "$1" && pwd); tlc=$(realpath "$2"); work=$(mkdir -p "$3" && cd "$3" && pwd)
bad=0

# copy_plugin <name>: the tracked files that the gate reads, without history, in $work/<name>.
copy_plugin() {
	rm -rf "${work:?}/$1" && mkdir -p "$work/$1"
	(cd "$repo" && git ls-files plugins/TlaPlugin ci p2p/tla-plugin | tar -T - -cf -) | tar -x -C "$work/$1"
}

# expect <route> <output file> <pattern>...: every pattern must match a line of the output.
expect() {
	local route=$1 out=$2 pattern missing=0
	shift 2
	for pattern in "$@"; do
		if ! grep -Eq -- "$pattern" "$out"; then echo "  missing: $pattern"; missing=1; fi
	done
	if [ "$missing" -eq 0 ]; then echo "PASS $route"; else echo "FAIL $route (gate output: $out)"; bad=1; fi
}

# gate <name>: runs the gate of the copy, with one shared folder for the downloaded jars. Prints the exit status.
gate() {
	"$work/$1/plugins/TlaPlugin/gate.sh" "$home" "$tlc" "$work/gate" >"$work/$1.out" 2>&1
	echo $?
}

copy_plugin route8
cat >"$work/route8/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/DropsResult.java" <<'JAVA'
package org.tzi.use.tla.core;

public final class DropsResult {
	public void run() {
		TlaGenerator.generate(null);
	}
}
JAVA
status=$(gate route8)
if [ "$status" -eq 0 ]; then echo "  the gate accepted route 8"; bad=1; fi
expect "route 8 (R15, dropped result)" "$work/route8.out" \
	'DropsResult\.java:[0-9]+: error: \[CheckReturnValue\]' '^gate: main-compile FAILED'

copy_plugin route15
main=$work/route15/plugins/TlaPlugin/src/main/java/org/tzi/use/tla
cat >"$main/core/CoreWritesFile.java" <<'JAVA'
package org.tzi.use.tla.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CoreWritesFile {
	public void write(Path path) throws IOException {
		Files.writeString(path, "x");
	}
}
JAVA
sed -i 's/^public final class SpecWriter {$/&\n\tpublic static final class Raw {\n\t}/' "$main/store/SpecWriter.java"
status=$(gate route15)
if [ "$status" -eq 0 ]; then echo "  the gate accepted routes 1 and 5"; bad=1; fi
expect "route 1 (R7a, file write in core)" "$work/route15.out" \
	'violation R7a core: .*CoreWritesFile.*java\.nio\.file\.Files\.writeString' '^gate: junit FAILED'
# shellcheck disable=SC2016 # the dollar signs are literal regular-expression characters
expect "route 5 (R8 and R9, hidden public class in a port)" "$work/route15.out" \
	'violation R8: Class <org\.tzi\.use\.tla\.store\.SpecWriter\$Raw> is public' \
	'extra org\.tzi\.use\.tla\.store\.SpecWriter: public nested class org\.tzi\.use\.tla\.store\.SpecWriter\$Raw'
exit "$bad"
