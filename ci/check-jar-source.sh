#!/usr/bin/env bash
# Checks that the distribution ships the plugin jars that this reactor built: each jar in
# use-assembly/target/plugins must be byte-identical to the jar in its module's target/.
# A jar fetched from elsewhere, or a jar with no module, fails the check.
# Run it after `mvn verify` at the repository root. Needs only bash and cmp.
# Usage: ci/check-jar-source.sh
set -euo pipefail

[ "$#" -eq 0 ] || { sed -n '2,6p' "$0" >&2; exit 2; }
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
shipped="$root/use-assembly/target/plugins"

# The jar each module builds, and the module folder.
declare -A module=(
	[ModelValidatorPlugin.jar]=plugins/ModelValidator
	[TlaPlugin.jar]=plugins/TlaPlugin
)

fail=0
err() { echo "ERROR: $*" >&2; fail=1; }

for jar in "${!module[@]}"; do
	[ -f "$shipped/$jar" ] || err "use-assembly/target/plugins/$jar is missing"
done
for path in "$shipped"/*.jar; do
	[ -f "$path" ] || continue
	jar=$(basename "$path")
	if [ -z "${module[$jar]:-}" ]; then
		err "use-assembly/target/plugins/$jar comes from no module of this reactor"
	elif [ ! -f "$root/${module[$jar]}/target/$jar" ]; then
		err "${module[$jar]}/target/$jar is missing: run mvn verify at the repository root first"
	elif ! cmp -s "$path" "$root/${module[$jar]}/target/$jar"; then
		err "use-assembly/target/plugins/$jar differs from ${module[$jar]}/target/$jar"
	else
		echo "OK: $jar is the jar of ${module[$jar]}"
	fi
done

[ "$fail" -eq 0 ] || exit 1
echo "JAR SOURCE OK"
