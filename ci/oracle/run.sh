#!/usr/bin/env bash
# Run the ModelValidator end to end on every USE model of a corpus, then judge each solution
# with USE's own check. Each model is solved with the default bounds the validator writes, then
# with wide bounds derived from them by widen.sh. A model with a witness, a file beside it with the
# same name and the extension .cmd, .in or .soil whose "!" commands build a state USE's check
# accepts, is also solved with the exact sizes of that state, derived by witness.sh; the validator
# must find a solution there. A witness whose replay times out, whose state USE's check does not
# accept or has no object, or whose model has no default properties file, gets a SKIPPED row.
# Uses java and timeout from PATH.
# Usage: ci/oracle/run.sh <USE install dir> <plugin jar dir> <corpus dir> <out dir>
#   USE install dir: the unpacked USE binary release (searched for lib/use-gui.jar)
#   plugin jar dir:  holds ModelValidatorPlugin.jar
#   corpus dir:      searched for *.use files; each one is a case
# A SAT solution whose state USE's check accepts is also checked against the bounds of its
# properties file by bounds.sh: the default run gets the class and association counts only, the
# wide and witness runs every key. A breach is check "bounds" in the row, its note is the first
# line of <out dir>/cases/<n>/<bounds>.bounds.txt, and it counts as a failure.
# Outputs: <out dir>/oracle.tsv, a default row, a wide row and, for a model with a witness, a
#          witness row per model in sorted order, <out dir>/metrics.tsv, a row per run of the
#          validator with the size of its problem and the time of each phase, n/a where the output
#          holds none, and <out dir>/cases/<n>/output.txt, wide.txt, replay.txt and witness.txt, the
#          raw USE outputs of the n-th model.
#          Exits 1 if and only if a SAT solution fails USE's check or the bounds of its properties
#          file, the witness bounds are UNSAT, or widen.sh, witness.sh or bounds.sh fails.
# Exits 2 with "missing input: <path>" when the USE install dir, its lib/use-gui.jar, the
# ModelValidatorPlugin.jar or the corpus dir is absent. It builds none of them.
# ORACLE_TIMEOUT sets the seconds allowed per run of USE, up to four per model (default 120).
set -euo pipefail

[ "$#" -eq 4 ] || { sed -n '2,27p' "$0" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
for input in "$1" "$2/ModelValidatorPlugin.jar" "$3"; do
  [ -e "$input" ] || { echo "missing input: $input" >&2; exit 2; }
done
usedir="$(cd "$1" && pwd)"
jars="$(cd "$2" && pwd)"
corpus="$(cd "$3" && pwd)"

# The release zip may or may not have a top folder: look for the jar instead of assuming a path.
usegui="$(find "$usedir" -path '*/lib/use-gui.jar' -not -path '*/lib/plugins/*' | sort | sed -n 1p)"
[ -n "$usegui" ] || { echo "missing input: $1/lib/use-gui.jar" >&2; exit 2; }
usehome="$(dirname "$(dirname "$usegui")")"
mkdir -p "$4"
out="$(cd "$4" && pwd)"
limit="${ORACLE_TIMEOUT:-120}"

# A private USE copy whose plugins are the jars under test. USE refuses a second plugin of the
# same name, so the bundled builds go first.
if [ ! -d "$out/use" ]; then
  mkdir -p "$out/use"
  cp -r "$usehome/lib" "$out/use/"
  # etc holds USE's settings, oclextensions the OCL extension operations some models call;
  # USE looks for both beside lib.
  for d in etc oclextensions; do
    if [ -d "$usehome/$d" ]; then cp -r "$usehome/$d" "$out/use/"; fi
  done
  rm -f "$out/use/lib/plugins"/ModelValidatorPlugin-*.jar
  cp "$jars/ModelValidatorPlugin.jar" "$out/use/lib/plugins/"
fi

# Default bounds: with no properties file, mv -validate writes <model>.properties next to the
# model and solves with it. "info state" counts the solution's objects. "info model" goes last, so
# the queries of the other runs can be read from its output.
printf 'mv -validate\ninfo state\ncheck\ninfo model\nexit\n' >"$out/commands.cmd"

# Sorted with the C locale, so the order does not depend on the runner.
mapfile -t models < <(cd "$corpus" && find . -name '*.use' -type f | sed 's|^\./||' | LC_ALL=C sort)
[ "${#models[@]}" -gt 0 ] || { echo "no .use file under $corpus" >&2; exit 1; }

tsv="$out/oracle.tsv"
printf 'model\tbounds\tverdict\tcheck\tobjects\terrors\tseconds\tnote\n' >"$tsv"
metrics="$out/metrics.tsv"
printf 'model\tbounds\tverdict\tbitwidth\tatoms\tintegers\tvariables\tprimary\tclauses\tuse to kodkod ms\tkodkod to sat ms\tsolving ms\n' >"$metrics"
failures=0

# Runs USE on the model of the current case with a command file and sets status to its exit
# status. Usage: use_run <command file> <output file name>
use_run() {
  status=0
  (cd "$dir" && timeout --kill-after=10 "$limit" java -Djava.awt.headless=true -Djava.util.prefs.userRoot="$dir" -Djava.io.tmpdir="$dir" -jar "$out/use/lib/use-gui.jar" \
    -nogui -nr "$(basename "$model")" "$1" </dev/null >"$2" 2>&1) || status=$?
}

# Runs use_run, then adds the row of the given bounds to the table. A SAT row whose check passed is
# then checked against the bounds of its properties file: the default run gets the count bounds only,
# its other keys come from the validator's own file, which the queries cannot be written for.
# Usage: solve <bounds> <command file> <output file name> <properties file>
solve() {
  local start status seconds row verdict check objects errors note rc
  start="$EPOCHREALTIME"
  use_run "$2" "$3"
  seconds="$(awk -v a="$start" -v b="$EPOCHREALTIME" 'BEGIN { printf "%.1f", b - a }')"
  row="$("$here/parse.sh" "$dir/$3" "$status")"
  IFS=$'\t' read -r verdict check objects errors note <<<"$row"
  if [ "$verdict" = SAT ] && [ "$check" = ok ]; then
    local mode=()
    [ "$1" != default ] || mode=(--counts)
    rc=0
    "$here/bounds.sh" check "${mode[@]}" "$4" "$dir/$3" "$dir/output.txt" >"$dir/$1.bounds.txt" 2>&1 || rc=$?
    if [ "$rc" -ne 0 ]; then
      check=bounds
      note="$(head -n 1 "$dir/$1.bounds.txt" | tr '\t\r' '  ' | cut -c1-200)"
      [ -n "$note" ] || note="bounds.sh exited $rc"
    fi
  fi
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$model" "$1" "$verdict" "$check" "$objects" "$errors" "$seconds" "$note" >>"$tsv"
  printf '%s\t%s\t%s\t%s\n' "$model" "$1" "$verdict" "$("$here/metrics.sh" "$dir/$3")" >>"$metrics"
  echo "[$n/${#models[@]}] $model, $1 bounds: $verdict, check $check, $objects objects, $errors errors, ${seconds}s"
  case "$check" in fail | bounds) failures=$((failures + 1)) ;; esac
  # The witness state meets the witness bounds, so UNSAT is a wrong answer.
  if [ "$1" = witness ] && [ "$verdict" = UNSAT ]; then failures=$((failures + 1)); fi
}

# Adds a SKIPPED row of the given bounds to the table. Usage: skip <bounds> <reason>
skip() {
  printf '%s\t%s\tSKIPPED\tn/a\tn/a\t0\t0.0\t%s\n' "$model" "$1" "$2" >>"$tsv"
  echo "[$n/${#models[@]}] $model, $1 bounds: SKIPPED, $2"
}

n=0
for model in "${models[@]}"; do
  n=$((n + 1))
  dir="$out/cases/$(printf '%03d' "$n")"
  rm -rf "$dir"
  mkdir -p "$dir"
  # The whole folder, for the models it imports; the validator writes its properties file there.
  cp -r "$corpus/$(dirname "$model")/." "$dir/"
  defaults="$dir/$(basename "$model" .use).properties"
  solve default "$out/commands.cmd" output.txt "$defaults"
  if [ -f "$defaults" ]; then
    # Wide bounds: wide.properties, derived from the default ones, in the case folder.
    "$here/widen.sh" "$defaults" >"$dir/wide.properties"
    # USE resolves a file named in a command file against the folder of that command file. The
    # queries of bounds.sh come after "check" and before "exit", from the model output.
    { printf 'mv -validate wide.properties\ninfo state\ncheck\n'
      "$here/bounds.sh" queries "$dir/wide.properties" "$dir/output.txt"
      printf 'exit\n'; } >"$dir/wide.cmd"
    solve wide "$dir/wide.cmd" wide.txt "$dir/wide.properties"
  else
    # The validator writes the file even for a model it refuses; a missing one is still reported.
    skip wide "no default properties file to widen"
  fi
  witness=""
  for ext in cmd in soil; do
    candidate="$corpus/${model%.use}.$ext"
    if [ -f "$candidate" ] && grep -q '^!' "$candidate"; then witness="$candidate"; break; fi
  done
  if [ -z "$witness" ]; then
    :
  elif [ ! -f "$defaults" ]; then
    skip witness "no default properties file to derive the witness bounds from"
  else
    # Replay the witness, print the model and state witness.sh reads, then run USE's check.
    { grep '^!' "$witness"; printf 'info model\ninfo state\ncheck\nexit\n'; } >"$dir/replay.cmd"
    use_run "$dir/replay.cmd" replay.txt
    IFS=$'\t' read -r check objects failure < <("$here/state.sh" "$dir/replay.txt")
    if [ "$status" -eq 124 ] || [ "$status" -eq 137 ]; then
      skip witness "the replay of $(basename "$witness") timed out"
    elif [ "$check" != ok ]; then
      skip witness "USE's check does not accept the state of $(basename "$witness"): $failure"
    elif [ "$objects" = 0 ] || [ "$objects" = unknown ]; then
      skip witness "the state of $(basename "$witness") has no object"
    else
      "$here/witness.sh" "$defaults" "$dir/replay.cmd" "$dir/replay.txt" "$dir/output.txt" >"$dir/witness.properties"
      { printf 'mv -validate witness.properties\ninfo state\ncheck\n'
        "$here/bounds.sh" queries "$dir/witness.properties" "$dir/output.txt"
        printf 'exit\n'; } >"$dir/witness.cmd"
      solve witness "$dir/witness.cmd" witness.txt "$dir/witness.properties"
    fi
  fi
done

echo "oracle: ${#models[@]} models, $failures failures (a solution USE's check rejects, or UNSAT witness bounds); table in $tsv"
[ "$failures" -eq 0 ]
