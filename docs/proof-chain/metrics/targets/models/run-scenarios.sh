#!/bin/bash
# Runs every <name>/scenarios/*.cmd under the real USE shell and compares the answers, errors and
# invariant verdicts that USE prints with the .expected file. A scenario named faulty-* runs on faulty.use.
# USE_HOME: the folder that `bazel build //use-assembly:use_home` makes.
cd "$(dirname "$0")" || exit 2
USE_HOME=${USE_HOME:?the absolute path of a built USE home}
[ -f "$USE_HOME/lib/use-gui.jar" ] || { echo "No USE at '$USE_HOME'. Set USE_HOME."; exit 2; }
run=0 failed=0
for expected in */scenarios/*.expected; do
  scenario=${expected%.expected}
  name=${scenario%%/*}
  case ${scenario##*/} in faulty-*) model=$name/faulty.use ;; *) model=$name/$name.use ;; esac
  output=$(timeout 30 java -XX:TieredStopAtLevel=1 -jar "$USE_HOME/lib/use-gui.jar" -H="$USE_HOME" -nogui -nr \
    "$model" "$scenario.cmd" 2>&1 </dev/null)
  status=$?
  actual=$(grep -E '^(->|Error|Warning|<input>|.*(\.use|\.cmd):[0-9]|checked [0-9]+ invariant)|FAILED|[Mm]ultiplicity|postcondition' <<<"$output" |
    sed -E 's/ in [0-9.]+s,/,/')
  run=$((run + 1))
  if [ $status -eq 0 ] && [ "$actual" == "$(cat "$expected")" ]; then
    echo "PASS $scenario"
  else
    failed=$((failed + 1))
    echo "FAIL $scenario (exit status $status)"
    diff "$expected" <(echo "$actual")
  fi
done
for command in */scenarios/*.cmd; do
  [ -f "${command%.cmd}.expected" ] || { echo "FAIL $command has no expected end"; failed=$((failed + 1)); }
done
echo "$run scenarios, $failed failed"
[ $run -gt 0 ] && [ $failed -eq 0 ]
