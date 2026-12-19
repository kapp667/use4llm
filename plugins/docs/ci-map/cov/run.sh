#!/usr/bin/env bash
# Rerun the CI jobs of pr.yml and oracle.yml on the worktree, with every bash process traced to
# one file per job (BASH_ENV turns on xtrace with ${BASH_SOURCE}:${LINENO}; bash ignores PS4 from
# the environment when it runs as root) and every Python process under coverage.py.
# Usage: run.sh <worktree> <out dir> [job...]   Jobs: light maven use-skills oracle tla
# Writes <out>/<job>.xtrace, <out>/py/.coverage.*, and one line per command to <out>/steps.tsv.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
wt="$(cd "$1" && pwd)"; cov="$(mkdir -p "$2" && cd "$2" && pwd)"; shift 2
jobs=("$@"); [ ${#jobs[@]} -gt 0 ] || jobs=(light maven use-skills oracle tla)
tmp="$cov/tmp"; mkdir -p "$tmp"

mkdir -p "$cov/site"
cp "$here/bashenv.sh" "$cov/bashenv.sh"
cp "$here/sitecustomize.py" "$cov/site/sitecustomize.py"
printf '[run]\nparallel = True\ndata_file = %s/py/.coverage\n' "$cov" >"$cov/coveragerc"
export BASH_ENV="$cov/bashenv.sh" COVERAGE_PROCESS_START="$cov/coveragerc" PYTHONPATH="$cov/site"

step() { # step <job> <command...>: runs in the worktree, logs exit status and seconds
	local job=$1; shift
	local s=$EPOCHREALTIME
	(cd "$wt" && COV_TRACE="$cov/$job.xtrace" bash -c "$*") >>"$cov/$job.log" 2>&1
	local rc=$?
	printf '%s\t%s\t%s\t%s\n' "$job" "$rc" "$(awk -v a="$s" -v b="$EPOCHREALTIME" 'BEGIN{printf "%.1f", b-a}')" "$*" >>"$cov/steps.tsv"
}

use_home() { # USE 7.5.0 release, fetched once and checked like pr.yml does
	if [ ! -f "$tmp/use/use-7.5.0/lib/use-gui.jar" ] && [ ! -f "$tmp/use/lib/use-gui.jar" ]; then
		curl -fsSL -o "$tmp/use.zip" https://github.com/useocl/use/releases/download/v7.5.0/use-7.5.0-use-bin.zip
		echo "9b5a49d1d2345e65d1da8518008887e8bc12df388b6eef08228c5a1052618d10  $tmp/use.zip" | sha256sum --check >>"$cov/setup.log"
		unzip -q -o "$tmp/use.zip" -d "$tmp/use"
	fi
	dirname "$(dirname "$(find "$tmp/use" -path '*/lib/use-gui.jar' | sort | sed -n 1p)")"
}

for job in "${jobs[@]}"; do
	case "$job" in
	light)
		step light bash ci/test-select-checks.sh
		step light bash ci/select-checks.sh origin/develop HEAD
		step light bash ci/hygiene.sh origin/develop..HEAD
		step light bash ci/check-role-split.sh origin/develop HEAD
		step light bash ci/tla-base-check.sh "origin/TLA+~10..origin/TLA+"
		step light python3 ci/pstack-extends.py
		step light bash ci/test-pstack-extends.sh
		step light bash ci/test-upstream-intake.sh
		step light bash ci/test-check-role-split.sh
		step light 'for t in .claude/hooks/test-*.sh; do bash "$t"; done'
		step light bash ci/verification-sync.sh
		step light bash ci/plugin-skill-sync.sh
		step light .claude/skills/verify-prototype-to-production/scripts/selftest.sh
		step light python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py p2p/tla-plugin
		;;
	maven)
		step maven mvn -o -B -P checks verify
		step maven bash ci/check-jar-source.sh
		step maven 'bash use-assembly/check-plugins.sh use-assembly/target/use-*-use-bin.zip'
		;;
	use-skills)
		h="$(use_home)"
		step use-skills mvn -o -B -pl use-core,use-gui -am package -DskipTests
		step use-skills bash ci/skill-checks.sh "$h"
		;;
	oracle)
		rm -rf "$tmp/use-dist" "$tmp/use-tests" "$tmp/use-src" "$tmp/oracle"
		mkdir -p "$tmp/use-dist" "$tmp/use-tests"
		(cd "$wt" && unzip -q use-assembly/target/use-*-use-bin.zip -d "$tmp/use-dist")
		git init -q "$tmp/use-src" && git -C "$tmp/use-src" fetch -q --depth 1 https://github.com/useocl/use.git refs/tags/v7.5.0 &&
			git -C "$tmp/use-src" archive FETCH_HEAD use-core/src/test/resources use-gui/src/it/resources | tar -x -C "$tmp/use-tests"
		rm -rf "$tmp/use-src"
		step oracle ci/oracle/bounds-tests/run.sh
		examples="$(find "$tmp/use-dist" -type d -name examples -not -path '*/examples/*' | sort | sed -n 1p)"
		plugins="$(dirname "$examples")/lib/plugins"
		for corpus in examples tests; do
			if [ "$corpus" = examples ]; then dir="$examples"; else dir="$tmp/use-tests"; fi
			step oracle ci/oracle/run.sh "$tmp/use-dist" "$plugins" "$dir" "$tmp/oracle/$corpus"
			step oracle ci/oracle/compare.sh "ci/oracle/expected/$corpus.tsv" "$tmp/oracle/$corpus/oracle.tsv"
		done
		rm -rf "$tmp/oracle" "$tmp/use-dist" "$tmp/use-tests"
		;;
	tla)
		h="$(use_home)"
		step tla USE_RELEASE="$h" USE_FORK="$wt" TLA2TOOLS="$wt/plugins/TlaPlugin/checks/target/tla/tla2tools.jar" \
			prototypes/use-to-tla/ci/tla-ci.sh "$tmp/tla-out"
		rm -rf "$tmp/tla-out"
		;;
	esac
done
echo DONE >"$cov/done"
