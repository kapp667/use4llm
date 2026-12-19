#!/usr/bin/env bash
# Read-only check that a USE home, a plugin jar and a tla2tools.jar are worth driving.
# Usage: doctor.sh <USE home> <plugin jar> [tla2tools.jar]
# Prints one line per check and ends with "doctor: worth driving" (exit 0) or "doctor: NOT worth driving" (exit 1).
# shellcheck disable=SC2034,SC2016 # check() runs each condition with eval: the single quotes defer expansion to the eval, and the variables are read there
set -uo pipefail
if [ "$#" -lt 2 ]; then
	echo "usage: doctor.sh <USE home> <plugin jar> [tla2tools.jar]" >&2
	exit 2
fi
home=$1 jar=$2 tlc=${3:-}
# The tla command check runs java inside a probe folder, so a relative home must become absolute.
home=$(cd "$home" 2>/dev/null && pwd) || home=$1
TLC_SHA=df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469
bad=0
check() {
	if eval "$2" >/dev/null 2>&1; then echo "doctor: $1 ok"; else echo "doctor: $1 FAILED"; bad=1; fi
}
check "java 21 or later" '[ "$(java -XshowSettings:properties -version 2>&1 | sed -n "s/.*java.specification.version = //p")" -ge 21 ]'
check "use-gui.jar in the USE home" '[ -f "$home/lib/use-gui.jar" ]'
check "use-core jar in the USE home" 'ls "$home"/lib/use-core-*.jar'
check "etc/use.properties in the USE home" '[ -e "$home/etc/use.properties" ]'
# unzip -l with a member name exits non-zero when the jar lacks it. Piping the whole listing into grep -q
# fails at random under pipefail: grep exits at the first match and unzip dies of SIGPIPE.
check "plugin jar holds useplugin.xml" 'unzip -l "$jar" useplugin.xml'
check "plugin jar holds TlaCommand" 'unzip -l "$jar" org/tzi/use/tla/shell/TlaCommand.class'
probe=$(mktemp -d)
here=$(cd "$(dirname "$0")" && pwd)
check "private USE home with the plugin" '"$here/use-home.sh" "$home" "$jar" "$probe/home"'
check "USE 7.5.0 loads the plugin's tla command" 'printf "tla\n" | (cd "$probe" && java -Djava.util.prefs.userRoot="$probe" -Djava.io.tmpdir="$probe" -jar "$home/lib/use-gui.jar" -H="$probe/home" -nogui -nr 2>&1) | grep -q "USE version 7.5.0" && printf "tla\n" | (cd "$probe" && java -Djava.util.prefs.userRoot="$probe" -Djava.io.tmpdir="$probe" -jar "$home/lib/use-gui.jar" -H="$probe/home" -nogui -nr 2>&1) | grep -q "tla: TLA_USAGE"'
rm -rf "$probe"
if [ -n "$tlc" ]; then
	check "tla2tools.jar has the pinned sha256" '[ "$(sha256sum "$tlc" | cut -c1-64)" = "$TLC_SHA" ]'
fi
if [ "$bad" -eq 0 ]; then echo "doctor: worth driving"; else echo "doctor: NOT worth driving"; exit 1; fi
