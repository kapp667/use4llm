#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests), runs end-to-end
# cases for the SOIL statement `assert` through the real shell, prints PASS/FAIL per case.
# With JAR=<use-gui.jar> set, the build is skipped and that jar is used.
WT=$(cd "$1" && pwd)
H=${MV_HOME:-$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0}
HERE=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
if [ -z "$JAR" ]; then
  (cd "$WT" && mvn -q -B -o -DskipTests -pl use-core,use-gui -am package >"$TMP/build.log" 2>&1) \
    || { echo "BUILD FAILED, see $TMP/build.log"; echo "SOME FAIL"; exit 1; }
  JAR="$WT/use-gui/target/use-gui.jar"
fi
[ -f "$JAR" ] || { echo "no jar at $JAR"; echo "SOME FAIL"; exit 1; }

FAILED=0

# use <model> <cmd>: prints the transcript (stdout and stderr) and the exit code
use() {
  java -jar "$JAR" -H="$H" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up'
  echo "exit=${PIPESTATUS[0]}"
}

# check <case> <transcript> <expected line>...: PASS when every line occurs in the transcript as a whole line
check() {
  local name=$1 out=$2; shift 2
  local ok=1 line
  for line in "$@"; do
    printf '%s\n' "$out" | grep -qxF -- "$line" || { ok=0; echo "  missing: $line"; }
  done
  if [ $ok = 1 ]; then echo "PASS $name"; else echo "FAIL $name"; FAILED=1; fi
}

# control: `assert` as a plain attribute name works today and must keep working
cat >"$TMP/ctl.use" <<'EOF'
model Ctl
class K
attributes
  assert : Boolean init: false
end
EOF
cat >"$TMP/ctl.cmd" <<'EOF'
!new K('k')
!k.assert := true
?k.assert
EOF
OUT=$(use "$TMP/ctl.use" "$TMP/ctl.cmd")
check control-assert-as-name "$OUT" "ctl.cmd> ?k.assert" "-> true : Boolean" "exit=0"

# H1: a failing assert in a nested call undoes the outer call too
cat >"$TMP/nest.use" <<'EOF'
model Nest
class C
attributes
  n : Integer init: 0
operations
  outer()
  begin
    self.n := 1;
    self.inner();
    self.n := 3
  end
  inner()
  begin
    self.n := 2;
    assert self.n = 99, 'inner failed'
  end
end
EOF
cat >"$TMP/nest.cmd" <<'EOF'
!new C('c')
!c.outer()
?c.n
info opstack
?'after'
EOF
OUT=$(use "$TMP/nest.use" "$TMP/nest.cmd")
check nested-call "$OUT" "Error: Assertion \`(self.n = 99)' is false." "  inner failed" "-> 0 : Integer" "no active operations." "-> 'after' : String" "exit=0"

# H2: a String condition in a model is a load error and exit code 1
cat >"$TMP/str.use" <<'EOF'
model Str
class C
attributes
  s : String
operations
  bad()
  begin
    assert self.s
  end
end
EOF
echo '?1' >"$TMP/str.cmd"
OUT=$(use "$TMP/str.use" "$TMP/str.cmd")
check non-boolean-string-model "$OUT" "str.use:8:4: Assertion condition must be of Boolean type, found String." "exit=1"

# H3: collection conditions, undefined Boolean, oclIsUndefined in the shell
cat >"$TMP/sh.use" <<'EOF'
model Sh
class C
attributes
  n : Integer init: 0
  s : String
  b : Boolean
end
EOF
cat >"$TMP/sh.cmd" <<'EOF'
!new C('c')
!assert Set{1, 2}->includes(2)
!assert Set{1, 2}->includes(5), 'five is missing'
!assert c.s.oclIsUndefined()
!assert c.b
!assert c.b, 'b unset'
!assert c.n = 0 and not c.s.oclIsUndefined()
?'after'
EOF
OUT=$(use "$TMP/sh.use" "$TMP/sh.cmd")
check shell-conditions "$OUT" \
  "Error: Assertion \`Set {1,2}->includes(5)' is false." "  five is missing" \
  "Error: Assertion \`c.b' is undefined." "  b unset" \
  "Error: Assertion \`((c.n = 0) and not c.s.isUndefined)' is false." \
  "-> 'after' : String" "exit=0"

# H4: a failed assert in the middle of a shell sequence undoes the earlier and skips the later statements
cat >"$TMP/seq.cmd" <<'EOF'
!new C('c')
!c.n := 1; assert c.n = 2, 'not two'; c.n := 9
?c.n
!c.n := 2; assert c.n = 2; c.n := 9
?c.n
EOF
OUT=$(use "$TMP/sh.use" "$TMP/seq.cmd")
check shell-sequence "$OUT" "Error: Assertion \`(c.n = 2)' is false." "  not two" "-> 0 : Integer" "-> 9 : Integer" "exit=0"

if [ $FAILED = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
