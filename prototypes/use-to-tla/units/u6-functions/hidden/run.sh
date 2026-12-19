#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests) and runs end-to-end cases of s->functions(t).
# Uses stdout and stderr of the jar as one ordered stream and drops the JAVA_TOOL_OPTIONS line.
W=$(cd "$1" && pwd); H=$(cd "$(dirname "$0")" && pwd)
source $SCRATCH/s3env.sh
(cd "$W" && forklock bazel build //use-assembly:use_home >/tmp/hidden-build.log 2>&1) || { echo "BUILD FAILED"; tail -5 /tmp/hidden-build.log; echo "SOME FAIL"; exit 1; }
J=$W/bazel-bin/use-assembly/use_home/lib/use-gui.jar
T=$(mktemp -d)
printf 'model Hid\nclass Sys\nattributes\n  pc : Map(Integer, Boolean)\nend\n' >$T/m.use
# run <cmd lines...>: prints the ordered output of the shell on the commands.
run() { printf '%s\n' "$@" >$T/c.cmd; forklock java -jar "$J" -H="$USE_RELEASE" -nogui -nr $T/m.use $T/c.cmd </dev/null 2>&1 | grep -v 'Picked up'; }
FAILS=0
ok() { if [ "$2" = ok ]; then echo "PASS $1"; else echo "FAIL $1 ($2)"; FAILS=1; fi; }
has() { grep -qF -- "$2" <<<"$1"; }

# control: neighbours keep working (passes today).
o=$(run '? Set{1, 2, 3}->powerset()->size()' '? Map{1 |-> true}->keys()')
if has "$o" '-> 8 : Integer' && has "$o" '-> Set{1} : Set(Integer)'; then ok control-neighbours ok; else ok control-neighbours "got: $o"; fi

# three keys, two values: eight maps; a specific one is in; the count with get(1)=true is half (a miss-one or partial-map build fails).
o=$(run '? Set{1, 2, 3}->functions(Set{true, false})->size()' \
  '? Set{1, 2, 3}->functions(Set{true, false})->exists(f | f = Map{1 |-> true, 2 |-> false, 3 |-> true})' \
  '? Set{1, 2, 3}->functions(Set{true, false})->select(f | f->get(1))->size()' \
  '? Set{1, 2, 3}->functions(Set{true, false})->forAll(f | f->keys() = Set{1, 2, 3})')
if [ "$(grep -c -- '-> 8 : Integer' <<<"$o")" = 1 ] && [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 2 ] && [ "$(grep -c -- '-> 4 : Integer' <<<"$o")" = 1 ]; then ok three-by-two ok; else ok three-by-two "got: $o"; fi

# the last map in the order is in (an enumeration that drops one map fails), and each single-key set is the exact literal.
o=$(run '? Set{1, 2}->functions(Set{true, false})->includes(Map{1 |-> true, 2 |-> true})' \
  '? Set{1, 2}->functions(Set{true, false})->includes(Map{1 |-> false, 2 |-> false})' \
  '? Set{1}->functions(Set{true, false}) = Set{Map{1 |-> true}, Map{1 |-> false}}' \
  '? Set{1}->functions(Set{true, false})->size()')
if [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 3 ] && has "$o" '-> 2 : Integer'; then ok every-map-present ok; else ok every-map-present "got: $o"; fi

# one key, three values, then two keys, three values: 3 and 9 maps, no partial and no extra-key map.
o=$(run '? Set{1}->functions(Set{1, 2, 3})->size()' '? Set{1, 2}->functions(Set{1, 2, 3})->size()' \
  '? Set{1, 2}->functions(Set{1, 2, 3})->exists(f | f->keys()->size() <> 2)')
if has "$o" '-> 3 : Integer' && has "$o" '-> 9 : Integer' && has "$o" '-> false : Boolean'; then ok three-values ok; else ok three-values "got: $o"; fi

# membership: a partial map and a map with an extra key or a value outside the range are not in the set; an attribute value is.
o=$(run '!create s : Sys' '!s.pc := Map{1 |-> true, 2 |-> false}' \
  '? Set{1, 2}->functions(Set{true, false})->includes(s.pc)' \
  '? Set{1, 2}->functions(Set{true, false})->includes(Map{1 |-> true, 2 |-> false, 3 |-> true})' \
  '? Set{1, 2}->functions(Set{true})->includes(s.pc)' \
  '? Set{1, 2, 3}->functions(Set{true, false})->includes(s.pc)')
if [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 1 ] && [ "$(grep -c -- '-> false : Boolean' <<<"$o")" = 3 ]; then ok includes-total-only ok; else ok includes-total-only "got: $o"; fi

# bound: 2^16 is allowed, 2^17 is an explicit error and never a size or a truncated set.
o=$(run '? Set{1..16}->functions(Set{1, 2})->size()' '? Set{1..17}->functions(Set{1, 2})->size()' '? Set{1..17}->functions(Set{1, 2})->isEmpty()')
if has "$o" '-> 65536 : Integer' && [ "$(grep -c 'Could not evaluate' <<<"$o")" = 2 ] && has "$o" 'a set with 17 elements' && has "$o" 'the limit is 65536 elements'; then ok bound-explicit-error ok; else ok bound-explicit-error "got: $o"; fi

# undefined: an undefined element anywhere gives undefined, never a defined set (and size stays undefined).
o=$(run '? Set{null}->functions(Set{true})' '? Set{1, 2}->functions(Set{true, null})->size()' '? Set{1, null, 2}->functions(Set{true})->isEmpty()')
if [ "$(grep -c -- '^-> null' <<<"$o")" = 3 ] && ! has "$o" 'Set{Map'; then ok undefined-element ok; else ok undefined-element "got: $o"; fi

# refusal: a Set receiver needs a Set argument; the message names both types.
o=$(run '? Set{1}->functions(true)' '? Set{1}->functions(Bag{true})')
if has "$o" 'Undefined operation `Set(Integer)->functions(Boolean)' && has "$o" 'Undefined operation `Set(Integer)->functions(Bag(Boolean))'; then ok refusal-messages ok; else ok refusal-messages "got: $o"; fi

rm -rf "$T"
if [ $FAILS = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
