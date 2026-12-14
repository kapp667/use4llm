#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests) and runs end-to-end Map cases.
# Uses stdout and stderr of the jar as one ordered stream and drops the JAVA_TOOL_OPTIONS lines.
W=$(cd "$1" && pwd)
source $SCRATCH/s3env.sh
(cd "$W" && forklock bazel build //use-assembly:use_home >/tmp/hidden-build-u5.log 2>&1) || { echo "BUILD FAILED"; tail -5 /tmp/hidden-build-u5.log; echo "SOME FAIL"; exit 1; }
J=$W/bazel-bin/use-assembly/use_home/lib/use-gui.jar
T=$(mktemp -d)
# usegui <model> <cmdfile>: prints the ordered output of the run.
usegui() { forklock java -jar "$J" -H="$USE_RELEASE" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v 'Picked up'; }
FAILS=0
ok() { if [ "$2" = ok ]; then echo "PASS $1"; else echo "FAIL $1 ($2)"; FAILS=1; fi; }
has() { grep -qF -- "$2" <<<"$1"; }

printf 'model Empty\nclass C end\n' >$T/empty.use
cat >$T/cnt.use <<'EOF'
model Cnt
class Counter
attributes
  cnt : Map(String, Integer)
operations
  bump(k : String)
  begin
    self.cnt := self.cnt->put(k, 1)
  end
end
EOF

# control: the other literals keep working (passes today).
printf '%s\n' '? Set{1, 2}->including(3)' '? Tuple{a = 1, b = 2}.b' >$T/c0
o=$(usegui $T/empty.use $T/c0)
if has "$o" '-> Set{1,2,3} : Set(Integer)' && has "$o" '-> 2 : Integer'; then ok control-other-literals ok; else ok control-other-literals "got: $o"; fi

# put keeps every old key: a wrong put that replaces the map fails here.
printf '%s\n' "? Map{1 |-> 'a'}->put(2, 'b')->put(3, 'c')->keys()" "? Map{1 |-> 'a'}->put(2, 'b')->put(3, 'c')->get(1)" "? Map{1 |-> 'a'}->put(2, 'b')->put(3, 'c')" >$T/p0
o=$(usegui $T/empty.use $T/p0)
if has "$o" '-> Set{1,2,3} : Set(Integer)' && has "$o" "-> 'a' : String" && has "$o" "-> Map{1 |-> 'a', 2 |-> 'b', 3 |-> 'c'} : Map(Integer, String)"; then ok put-keeps-old-keys ok; else ok put-keeps-old-keys "got: $o"; fi

# printing order is by key, never by insertion; string keys sort too.
printf '%s\n' "? Map{3 |-> 'c', 1 |-> 'a', 2 |-> 'b'}" "? Map{'b' |-> 2, 'a' |-> 1}" >$T/o0
o=$(usegui $T/empty.use $T/o0)
if has "$o" "-> Map{1 |-> 'a', 2 |-> 'b', 3 |-> 'c'} : Map(Integer, String)" && has "$o" "-> Map{'a' |-> 1, 'b' |-> 2} : Map(String, Integer)"; then ok printing-sorted-by-key ok; else ok printing-sorted-by-key "got: $o"; fi

# get on a missing key is undefined, never a value, also after a put.
printf '%s\n' "? Map{1 |-> 'a'}->get(2).oclIsUndefined()" "? Map{1 |-> 'a'}->put(2, 'b')->get(3).oclIsUndefined()" "? Map{1 |-> 'a'}->put(2, 'b')->get(2).oclIsUndefined()" >$T/g0
o=$(usegui $T/empty.use $T/g0)
if [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 2 ] && [ "$(grep -c -- '-> false : Boolean' <<<"$o")" = 1 ]; then ok get-missing-undefined ok; else ok get-missing-undefined "got: $o"; fi

# equality compares keys and values, not the way the map was built.
printf '%s\n' "? Map{1 |-> 'a'} = Map{1 |-> 'a', 2 |-> 'b'}" "? Map{1 |-> 'a'}->put(2, 'b') = Map{2 |-> 'b', 1 |-> 'a'}" "? Map{1 |-> 'a'}->put(2, 'b') <> Map{1 |-> 'a'}" >$T/e0
o=$(usegui $T/empty.use $T/e0)
if [ "$(grep -c -- '-> false : Boolean' <<<"$o")" = 1 ] && [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 2 ]; then ok equality-by-pairs ok; else ok equality-by-pairs "got: $o"; fi

# a String-keyed attribute grows across operation calls and keeps its old keys.
printf '%s\n' '!create c : Counter' "!c.cnt := Map{'x' |-> 0}" "!c.bump('y')" "!c.bump('x')" '? c.cnt' '? c.cnt->keys()' >$T/a0
o=$(usegui $T/cnt.use $T/a0)
if has "$o" "-> Map{'x' |-> 1, 'y' |-> 1} : Map(String, Integer)" && has "$o" "-> Set{'x','y'} : Set(String)"; then ok attribute-grows ok; else ok attribute-grows "got: $o"; fi

rm -rf "$T"
if [ $FAILS = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
