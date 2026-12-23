#!/usr/bin/env bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/two-variables-violated
# Compares the verdict of `tla -check` with USE's own `check`, on the real shell under -q.
# Usage: live.sh USE_HOME TLC_JAR SCRATCH (absolute paths). Prints "PASS live" (exit 0) or one "FAIL <case>" line per
# wrong case (exit 1).
# Judge: `check` is the last command of USE's script, so under -q its run exits 1 when an invariant is false there and
# 0 when all hold. A case "same" wants the plugin to exit 12 (a violated invariant) when USE exits 1, and 0 when USE
# exits 0. A case "refuse" has an invariant that is false in USE: the plugin must exit 3 (a partial pass) or 4 (a
# refusal) and name the given code in its verdict file.
set -uo pipefail
if [ "$#" -ne 3 ]; then echo "usage: live.sh USE_HOME TLC_JAR SCRATCH" >&2; exit 2; fi
home=$1; tlc=$2; mkdir -p "$3"; scratch=$(mktemp -d "$3/live.XXXXXX"); trap 'rm -rf "$scratch"' EXIT
bad=0

shell() { # script
	java -Djava.util.prefs.userRoot="$scratch" -Djava.io.tmpdir="$scratch" -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr -q m.use "$1" < /dev/null 2>&1
}

# case NAME MODE(same|refuse) USE_EXIT CODE: the model is in m.use and USE's script in use.cmd of the case folder.
judge() {
	local name=$1 mode=$2 want=$3 code=$4 rc uout urc ok=no
	cd "$scratch/$name" || exit 2
	printf 'tla -check -tlc %s out\nexit\n' "$tlc" > tla.cmd
	shell tla.cmd > tla.txt; rc=$?
	uout=$(shell use.cmd); urc=$?
	if [ "$urc" -ne "$want" ]; then echo "FAIL $name: USE exits $urc, the case expects $want"; echo "$uout" | grep -v '^Picked' | head -5; bad=1; return; fi
	if [ "$mode" = refuse ]; then
		if { [ "$rc" -eq 3 ] || [ "$rc" -eq 4 ]; } && grep -q "\"$code\"" out/tla-verdict.json; then ok=yes; fi
	elif [ "$rc" -eq $((urc * 12)) ]; then
		ok=yes
	fi
	if [ "$ok" = no ]; then echo "FAIL $name: USE exits $urc, the plugin exits $rc"; bad=1; fi
}

# model NAME CONSTRAINTS ATTRIBUTES STEP DECLARATIONS BODY [SETUP PARAMETERS] [SETUP BODY]
# Class C has a pool of 3; setup creates a second object. The step runs on every object.
model() {
	mkdir -p "$scratch/$1"
	cat > "$scratch/$1/m.use" <<USE
@tla(init="C::setup", invariants="every-state")
model Live
@tla(objects="3")
class C
attributes
  x : Integer init: 0
  $3
operations
  setup(${7:-})
  begin
    declare d : C;
    ${8:-d := new C}
  end
  @tla($4)
  bump()
  begin
    $5
    $6
  end
end
constraints
$2
USE
}

# process NAME CONSTRAINTS DECLARATIONS BODY OPERATIONS
process() {
	mkdir -p "$scratch/$1"
	cat > "$scratch/$1/m.use" <<USE
@tla(init="C::setup", invariants="every-state")
model Live
@tla(objects="2")
class C
operations
  setup()
  begin
    declare q : P;
    q := new P
  end
end
@tla(objects="1")
class P
attributes
  y : Integer init: 0
operations
  process run()
  begin
    $3
    $4
  end
  $5
end
constraints
$2
USE
}

use() { # NAME COMMANDS: two objects with x = 0, then the commands, then check
	printf '%s\n' "!new C('p')" "!new C('q')" '!p.x := 0' '!q.x := 0' "${@:2}" check > "$scratch/$1/use.cmd"
}
steps() { # NAME N: one process object, N steps, then check
	{ echo "!new P('q')"; for _ in $(seq "$2"); do echo 'step q'; done; echo check; } > "$scratch/$1/use.cmd"
}

call='step="call"'
up='if self.x < 2 then self.x := self.x + 1 end'
max=('!p.bump()' '!p.bump()' '!q.bump()' '!q.bump()')

# context variables
model one-false 'context a : C inv I: a.isUndefined() or a.x < 2' '' "$call" '' "$up"; use one-false "${max[@]}"; judge one-false same 1 ''
model one-true 'context a : C inv I: a.x < 3' '' "$call" '' "$up"; use one-true "${max[@]}"; judge one-true same 0 ''
model two-false 'context a, b : C inv I: a <> b implies a.x + b.x < 4' '' "$call" '' "$up"; use two-false "${max[@]}"; judge two-false same 1 ''
model two-true 'context a, b : C inv I: a <> b implies a.x + b.x < 5' '' "$call" '' "$up"; use two-true "${max[@]}"; judge two-true same 0 ''
model three-false 'context a, b, c : C inv I: a.x + b.x + c.x < 6' '' "$call" '' "$up"; use three-false "${max[@]}"; judge three-false same 1 ''
model three-true 'context a, b, c : C inv I: a.x + b.x + c.x < 7' '' "$call" '' "$up"; use three-true "${max[@]}"; judge three-true same 0 ''
model same-object 'context a, b : C inv I: a.x + b.x < 4' '' "$call" '' "$up"; use same-object "!p.bump()" "!p.bump()"; judge same-object same 1 ''
model next-to-self 'context C inv S: self.x < 3
context a : C inv I: a.x = 0 or a.isUndefined()' '' "$call" '' "$up"; use next-to-self '!p.bump()'; judge next-to-self same 1 ''
model undefined-result 'context a : C inv I: a.isUndefined() or a.x = 0 or a.u > 0' 'u : Integer' "$call" '' "$up"; use undefined-result '!p.bump()'; judge undefined-result same 1 ''
model shadowed 'context a : C inv I: a.x < 9 and C.allInstances()->forAll(a | a.x < 3)' '' "$call" '' "$up"; use shadowed "${max[@]}"; judge shadowed same 0 ''
process enabled-receiver 'context r : P inv I: not r.oclIsEnabled()' '' 'label A: self.y := 1' ''; steps enabled-receiver 0; judge enabled-receiver same 1 ''

# a variable that new assigns in one step and a later step reads
model new-then-label 'context C inv I: self.x < 5' '' 'calls="1"' 'declare v : C;' 'if C.allInstances()->size() < 3 then v := new C end; label L: if not v.isUndefined() then self.x := 5 end'
use new-then-label '!p.bump()'; judge new-then-label same 1 ''
process new-in-process 'context P inv I: self.y < 5' 'declare v : C;' 'label A: v := new C; label B: if not v.isUndefined() then self.y := 5 end' ''; steps new-in-process 2; judge new-in-process same 1 ''
process new-in-procedure 'context P inv I: self.y < 5' '' 'label A: self.go(); label B: self.y := self.y' 'go()
  begin
    declare v : C;
    label G: v := new C;
    label H: if not v.isUndefined() then self.y := 5 end
  end'; steps new-in-procedure 3; judge new-in-procedure same 1 ''

# a declared variable that nothing assigned is undefined: the value USE gives
model declared-only 'context C inv I: self.x < 2' '' "$call" 'declare v : Integer;' 'if v.isUndefined() and self.x < 2 then self.x := self.x + 1 end'; use declared-only "${max[@]}"; judge declared-only same 1 ''

# an init expression that reads its object, the object set or a query, and one that is closed
model init-self 'context C inv I: self.k = 5' 'k : Integer init: if self.isUndefined() then 5 else 7 endif' "$call" '' "$up"; use init-self; judge init-self refuse 1 INIT_READS_STATE
model init-instances 'context C inv I: self.k = 2' 'k : Integer init: C.allInstances()->size()' "$call" '' "$up"; use init-instances; judge init-instances refuse 1 INIT_READS_STATE
model init-closed 'context C inv I: self.k = 3' 'k : Integer init: let a : Integer = 1 in let b : Integer = 2 in a + b' "$call" '' "$up"; use init-closed; judge init-closed same 0 ''

# a parameter of the init operation, which no setting gives a value
model init-parameter 'context C inv I: not self.isUndefined() and self.x = 0' '' "$call" '' 'self.x := self.x' 'k : Integer' 'd := new C; if not k.isUndefined() then d.x := 1 end'
printf '%s\n' "!new C('p')" '!p.setup(3)' check > "$scratch/init-parameter/use.cmd"; judge init-parameter refuse 1 UNKNOWN_MODEL_ELEMENT

if [ "$bad" -eq 0 ]; then echo "PASS live"; fi
exit "$bad"
