#!/usr/bin/env bash
# Read-only check that this checkout is worth driving: Java 21 or later, a built use-gui.jar newer than
# every source, a USE home with etc/use.properties, a jar that knows the label statement and a jar that knows the assert statement.
# Usage: doctor.sh
# Prints one line per check, then "doctor: worth driving" or "doctor: not worth driving" (exit 1).
# USE_HOME: as for drive.sh. It writes only to a temporary folder that it removes.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root="$(cd "$here/../../../.." && pwd)"
jar="$root/bazel-bin/use-assembly/use_home/lib/use-gui.jar"
. "$root/ci/journeys/use-home.sh"
bad=0
ok() { echo "ok:   $1"; }
no() { echo "FAIL: $1"; bad=1; }

major="$(java -version 2>&1 | sed -n 's/.* version "\([0-9]*\).*/\1/p' | sed -n 1p)"
if [ -n "$major" ] && [ "$major" -ge 21 ]; then ok "java $major"; else no "java 21 or later is not on PATH (found: ${major:-none})"; fi

if [ -f "$USE_HOME/etc/use.properties" ]; then ok "USE home $USE_HOME"; else no "$USE_HOME has no etc/use.properties"; fi

if [ -f "$jar" ]; then
	ok "jar bazel-bin/use-assembly/use_home/lib/use-gui.jar"
	# A source newer than the jar means the jar under test is not this checkout.
	stale="$(find "$root/use-core/src/main" "$root/use-gui/src/main" -type f -newer "$jar" | sed -n 1p)"
	if [ -z "$stale" ]; then ok "the jar is newer than every source under use-core and use-gui"; else no "stale jar: ${stale#"$root"/} is newer; rebuild"; fi
	tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
	cp "$here/../journeys/label/model.use" "$tmp/"
	printf 'info model\nexit\n' >"$tmp/c.cmd"
	out="$(cd "$tmp" && timeout 60 java -Djava.awt.headless=true -Djava.util.prefs.userRoot="$tmp" -Djava.io.tmpdir="$tmp" -jar "$jar" -H="$USE_HOME" -nogui -nr model.use c.cmd </dev/null 2>&1 || true)"
	if grep -q '^USE version 7\.5\.0' <<<"$out"; then ok "USE 7.5.0 starts"; else no "USE did not start: $(printf '%s\n' "$out" | grep -v '^Picked up' | sed -n 1p)"; fi
	if grep -q '^ *label write:$' <<<"$out"; then ok "info model prints labels"; else no "the jar does not know the label statement"; fi
	cp "$here/../journeys/assert/model.use" "$tmp/model.use"
	out="$(cd "$tmp" && timeout 60 java -Djava.awt.headless=true -Djava.util.prefs.userRoot="$tmp" -Djava.io.tmpdir="$tmp" -jar "$jar" -H="$USE_HOME" -nogui -nr model.use c.cmd </dev/null 2>&1 || true)"
	if grep -q "^ *assert (self.n < 0), 'n must be negative';$" <<<"$out"; then ok "info model prints asserts"; else no "the jar does not know the assert statement"; fi
else
	no "no bazel-bin/use-assembly/use_home/lib/use-gui.jar; build first"
fi

if [ "$bad" -eq 0 ]; then echo "doctor: worth driving"; else echo "doctor: not worth driving"; exit 1; fi
