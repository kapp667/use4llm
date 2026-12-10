#!/usr/bin/env bash
# Run every entry point of the zone under trace.sh, with the arguments CI gives them.
# Needs plugins/ModelValidator/checks/target from Maven (runs/mvn-preit.log). translation-oracle runs last so that
# its 4 CPU-bound shards do not skew the other timings.
set -u
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
work="${CI_MAP_WORK:?set CI_MAP_WORK to a folder named ci-map outside the repository}/mv"
wt="$work/wt"; t="$wt/plugins/ModelValidator/checks/target"; r="$work/runs"
MV_CACHE="$t" "$here/trace.sh" journeys ci/run-journeys.sh "$wt" "$r/journeys" "$wt/ci/journeys"
"$here/trace.sh" bounds-tests ci/oracle/bounds-tests/run.sh
# oracle.yml, step "Download USE's test files", timed alone.
s=$EPOCHREALTIME
rm -rf "$r/use-src" "$r/use-tests"; git init -q "$r/use-src"
git -C "$r/use-src" fetch -q --depth 1 https://github.com/useocl/use.git refs/tags/v7.5.0
mkdir "$r/use-tests"
git -C "$r/use-src" archive FETCH_HEAD use-core/src/test/resources use-gui/src/it/resources | tar -x -C "$r/use-tests"
echo "rc=$? secs=$(echo "$EPOCHREALTIME - $s" | bc)" >"$r/download-tests.rc"
rm -rf "$r/use-src"
examples="$(find "$t/use" -type d -name examples -not -path '*/examples/*' | sort | sed -n 1p)"
plugins="$(dirname "$examples")/lib/plugins"
for corpus in examples tests; do
  if [ "$corpus" = examples ]; then dir="$examples"; else dir="$r/use-tests"; fi
  "$here/trace.sh" "oracle-$corpus" ci/oracle/run.sh "$t/use" "$plugins" "$dir" "$r/oracle/$corpus"
  "$here/trace.sh" "compare-$corpus" ci/oracle/compare.sh "ci/oracle/expected/$corpus.tsv" "$r/oracle/$corpus/oracle.tsv"
done
"$here/trace.sh" translation-oracle ci/translation-oracle/run.sh "$t/use" "$t/junit" "$r/translation-oracle"
echo DONE >"$r/runall.done"
