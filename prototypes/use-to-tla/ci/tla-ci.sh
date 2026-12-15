#!/usr/bin/env bash
# Rerun the checks of the USE to TLA+ prototype, in order, and stop at the first failure.
# Usage: prototypes/use-to-tla/ci/tla-ci.sh <out dir>
# Env:   USE_FORK    a checkout of kapp667/use4llm at branch TLA+ (its jars are built if missing)
#        USE_RELEASE an unpacked USE 7.5.0 release
#        TLA2TOOLS   the path of tla2tools.jar
#        TLA_CI_KEEP set to keep each step's folder after it passes (default: delete it; the log stays)
#        TLA_CI_ONLY the steps to run, separated by spaces (default: every step); a name with no step fails
#        TLA_CI_SKIP the steps to leave out, which another run lists in its TLA_CI_ONLY
# Each step writes its log to <out dir>/<step>.log and its own files to <out dir>/<step>/.
# Prints one PASS or FAIL line per step; the last line is `ALL TLA CHECKS PASS` only if every
# step exited 0. Any other last line, or a non-zero exit, is a failure.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
an="$here/../analysis"
out="${1:?usage: tla-ci.sh <out dir>}"
: "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}" "${TLA2TOOLS:?set TLA2TOOLS}"
mkdir -p "$out"; out="$(cd "$out" && pwd)"
export USE_FORK USE_RELEASE TLA2TOOLS
start=$SECONDS

prune() { # <name>: delete a passed step's folder (about 3.5 GB in all) unless TLA_CI_KEEP=1; the log stays
	[ -n "${TLA_CI_KEEP:-}" ] || rm -rf "${out:?}/${1:?}"
}

ran=" "
selected() { # <name>: true when TLA_CI_ONLY and TLA_CI_SKIP select the step
	case " ${TLA_CI_SKIP:-} " in *" $1 "*) return 1 ;; esac
	[ -z "${TLA_CI_ONLY:-}" ] && return 0
	case " $TLA_CI_ONLY " in *" $1 "*) return 0 ;; esac
	return 1
}
step() { # <name> <command...>: run in the out dir, log to <name>.log
	local name="$1"; shift
	selected "$name" || return 0
	ran="$ran$name "
	local t=$SECONDS rc=0
	touch "$out/.step-start"
	(cd "$out" && "$@") >"$out/$name.log" 2>&1 || rc=$?
	if [ "$rc" -eq 0 ]; then
		echo "PASS $name ($((SECONDS - t)) s)"
		[ "$name" = probe ] || prune "$name"
	else
		echo "FAIL $name (exit $rc, $((SECONDS - t)) s); last lines of $out/$name.log:"
		tail -20 "$out/$name.log" | sed 's/^/  /'
		# Scripts send tool output (the Bazel build, the translator build, TLC) to files of their own.
		find "$out" -name '*.txt' -newer "$out/.step-start" -print | while read -r f; do
			echo "  -- last lines of ${f#"$out"/}:"; tail -15 "$f" | sed 's/^/    /'
		done
		exit 1
	fi
}

step decision_rates python3 -I "$here/decision-rates.py"
step decision_rates_p2p python3 -I "$here/decision-rates.py" "$here/../../../p2p/tla-plugin/decisions.tsv"
step tla_lint_selftest "$here/tla-lint-selftest.sh"
step tla_lint_cfg python3 -I "$here/tla-lint.py" cfg "$here/../../../p2p/tla-plugin/handover/judges"
step readme_units python3 -I "$here/readme-units.py"
step tla_reference "$here/../../../.claude/skills/tla-reference/check.sh"
step probe "$an/tla-inventory/probe.sh" "$out/probe"
step coverage python3 -I "$an/coverage.py"
step probe_check python3 -I "$an/tla-inventory/probe_check.py" "$out/probe" \
	"$an/tla-inventory/tla-inventory.tsv" "$an/tla-inventory/probes"
prune probe # probe_check reads it, so the probe step keeps it until here
for n in 1 2 3 4 5 6; do
	step "s$n" "$an/phase-s/run-s$n.sh" "$out/s$n"
done
step u3a "$an/phase-s/run-u3a.sh" "$out/u3a"
step u3b "$an/phase-s/run-u3b.sh" "$out/u3b"
step i193 "$an/phase-s/run-193.sh" "$out/i193"
step await "$an/phase-s/run-await.sh" "$out/await"
step u8 "$an/phase-s/run-u8.sh" "$out/u8"
step u9a "$an/phase-s/run-u9a.sh" "$out/u9a"
step u9b "$an/phase-s/run-u9b.sh" "$out/u9b"
step u9c "$an/phase-s/run-u9c.sh" "$out/u9c"
step u4a "$an/phase-s/run-u4a.sh" "$out/u4a"
step u4b "$an/phase-s/run-u4b.sh" "$out/u4b"
step u7 "$an/phase-s/run-u7.sh" "$out/u7"
step u5 "$an/phase-s/run-u5.sh" "$out/u5"
step u6 "$an/phase-s/run-u6.sh" "$out/u6"
step u1 "$an/phase-s/run-u1.sh" "$out/u1"
step u2 "$an/phase-s/run-u2.sh" "$out/u2"
step e3 "$an/phase-e/run-e3.sh" "$out/e3"
step g1 "$an/phase-g/run-g1.sh" "$out/g1"

for name in ${TLA_CI_ONLY:-}; do
	case "$ran" in *" $name "*) ;; *) echo "FAIL $name: TLA_CI_ONLY names no step of tla-ci.sh"; exit 1 ;; esac
done
echo "total $((SECONDS - start)) s"
echo "ALL TLA CHECKS PASS"
