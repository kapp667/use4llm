#!/bin/bash
# usage: hidden/run.sh <worktree>
# Builds USE from the worktree (offline, tests skipped) and runs end-to-end cases of
# Set(T)->powerset() through the real shell. Prints PASS/FAIL per case, then ALL PASS or SOME FAIL.
WT=$(cd "$1" && pwd) || exit 2
HOME_USE=${USE_HOME:-$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0}
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
(cd "$WT" && bazel build //use-assembly:use_home >"$T/build.log" 2>&1) || { echo "FAIL build"; tail -20 "$T/build.log"; echo "SOME FAIL"; exit 1; }
JAR="$WT/bazel-bin/use-assembly/use_home/lib/use-gui.jar"
rm -f "$WT/docs/archunit-results/cycles-current-failure-report.txt"
fail=0

# run_case <name> <model-text> <cmd-text> <expected-output-lines>
# The shell's own echo lines (prompts, banner) are removed; what is left is compared as is.
run_case() {
  local name=$1 model=$2 cmds=$3 expected=$4
  printf '%s\n' "$model" > "$T/m.use"
  printf '%s\n' "$cmds" > "$T/c.cmd"
  timeout 120 java -jar "$JAR" -H="$HOME_USE" -nogui -nr "$T/m.use" "$T/c.cmd" 2>&1 \
    | grep -v '^Picked up' | grep -v '^USE version' | grep -v '^c\.cmd> ' | grep -v '^use> *$' > "$T/actual"
  printf '%s\n' "$expected" > "$T/expected"
  if diff -q "$T/expected" "$T/actual" >/dev/null; then echo "PASS $name"; else
    echo "FAIL $name"; diff "$T/expected" "$T/actual" | head -8 | sed 's/^/    /'; fail=1; fi
}

PLAIN='model P
class Item
attributes
  powerset : Integer
operations
  powerset() : Integer = 7
end'

# CONTROL (passes today): the name powerset stays usable in a model
run_case control-name-free "$PLAIN" '!create i1 : Item
?i1.powerset()
?Set{1,2}->including(3)' '-> 7 : Integer
-> Set{1,2,3} : Set(Integer)'

run_case sizes-and-nesting "$PLAIN" '?Set{1..12}->powerset()->size()
?Set{1,2}->powerset()->powerset()->size()
?Set{1,2,3}->powerset()->reject(s | s->isEmpty())->size()
?Set{oclUndefined(Integer)}->powerset()->size()' '-> 4096 : Integer
-> 16 : Integer
-> 7 : Integer
-> 2 : Integer'

run_case equality-and-subset-property "$PLAIN" '?Set{1,2}->powerset() = Set{Set{2,1},Set{},Set{2},Set{1}}
?let s = Set{5,6,7,8} in s->powerset()->forAll(t | s->includesAll(t))
?Set{1,2}->powerset()->select(s | s->size() = 1)->collect(s | s->any(true))->asSet()' '-> true : Boolean
-> true : Boolean
-> Set{1,2} : Set(Integer)'

MODEL_OP='model Q
class C
attributes
  n : Integer init: 0
operations
  subs(s : Set(Integer)) : Set(Set(Integer)) = s->powerset()
  count(k : Integer)
  begin
    self.n := Set{1..k}->powerset()->size()
  end
end'

run_case model-operation-uses-powerset "$MODEL_OP" "!new C('c')
?c.subs(Set{1,2})
?c.subs(Set{7})" '-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))
-> Set{Set{},Set{7}} : Set(Set(Integer))'

# an operation body whose powerset is too big fails explicitly and leaves n unchanged; the limit itself works
run_case limit-in-operation-body "$MODEL_OP" "!new C('c')
!c.count(4)
?c.n
!c.count(20)
?c.n" "-> 16 : Integer
Error: Evaluation of expression \`Set {1..k}->powerset->size' failed due to following reason:
  powerset() of a set with 20 elements would have 2^20 elements; the limit is 16 elements.
-> 16 : Integer"

run_case no-hang-no-truncation "$PLAIN" '?Set{1..30}->powerset()->size()
?Set{1..17}->select(x | true)->powerset()->isEmpty()
?Set{1..16}->powerset()->forAll(t | t->size() <= 16)' '-> Could not evaluate. powerset() of a set with 30 elements would have 2^30 elements; the limit is 16 elements.
-> Could not evaluate. powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.
-> true : Boolean'

[ $fail = 0 ] && echo "ALL PASS" || { echo "SOME FAIL"; exit 1; }
