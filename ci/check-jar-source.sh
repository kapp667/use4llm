#!/usr/bin/env bash
# Checks that a USE binary zip ships the plugin jars that this reactor built: each jar in the zip's
# lib/plugins that a module of this reactor builds must be byte-identical to the jar in that
# module's target/. A plugin jar of the reactor missing from the zip fails the check.
# The module plugins/assembly-checks runs it after use-assembly. Needs only bash, unzip and cmp.
# Usage: ci/check-jar-source.sh <use-*-use-bin.zip>
# Exit 0: every jar matches. Exit 1: a jar is missing from the zip or differs. Exit 2: an input,
# the zip or a module's jar, is missing.
set -euo pipefail

[ "$#" -eq 1 ] || { sed -n '2,8p' "$0" >&2; exit 2; }
zip=$1
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# The jar each module builds, and the module folder.
declare -A module=(
	[ModelValidatorPlugin.jar]=plugins/ModelValidator
	[TlaPlugin.jar]=plugins/TlaPlugin
)

[ -f "$zip" ] || { echo "missing input: $zip" >&2; exit 2; }
for jar in "${!module[@]}"; do
	built="$root/${module[$jar]}/target/$jar"
	[ -f "$built" ] || { echo "missing input: $built" >&2; exit 2; }
done

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
unzip -q "$zip" '*/lib/plugins/*.jar' -d "$work" 2>/dev/null || true

fail=0
err() { echo "ERROR: $*" >&2; fail=1; }

for jar in "${!module[@]}"; do
	shipped=$(find "$work" -path "*/lib/plugins/$jar" -type f | head -n 1)
	if [ -z "$shipped" ]; then
		err "lib/plugins/$jar is missing from $zip"
	elif ! cmp -s "$shipped" "$root/${module[$jar]}/target/$jar"; then
		err "lib/plugins/$jar in $zip differs from ${module[$jar]}/target/$jar"
	else
		echo "OK: $jar is the jar of ${module[$jar]}"
	fi
done

[ "$fail" -eq 0 ] || exit 1
echo "JAR SOURCE OK"
