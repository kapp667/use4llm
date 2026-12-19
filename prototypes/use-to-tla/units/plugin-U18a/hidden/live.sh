#!/usr/bin/env bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/check-stops-before-tlc
# U18a hidden live check. Usage: live.sh USE_HOME TLC_JAR SCRATCH, run from the root of a checkout (REPO overrides it).
# Builds nothing. Prints "PASS live" or one "FAIL <case>" line per failing case. Exit 0 on PASS, 1 otherwise.
set -u
H=$1; T=$2; D=$3; REPO=${REPO:-$PWD}
rm -rf "$D"; mkdir -p "$D"
fails=()
use_q() { # use_q DIR MODEL: tla -check under -q in DIR, prints the exit code
	printf 'tla -check -tlc %s out\nexit\n' "$T" > "$1/script.cmd"
	(cd "$1" && timeout 600 java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q "$2" script.cmd > run.txt 2>&1; echo $?)
}
step_model() { # step_model NAME SIGNATURE SETTING BODY_RHS
	cat <<M
@tla(invariants="every-state")
model $1

@tla(objects="1", step="new")
class Lamp
attributes
  on : Boolean init: false
  n : Integer init: 0
operations
  @tla(step="call"$3)
  set($2)
  begin
    self.on := b;
    self.n := self.n + $4
  end
  pre below: self.n < 2
end

constraints
context Lamp
  inv small: self.n <= 3
M
}

# Case self: the self-model exits 3 with partial_pass, the five steps of Run are translated and none is never enabled.
mkdir -p "$D/self"; cp "$REPO/plugins/TlaPlugin/model/tla-plugin.use" "$D/self/"
rc=$(use_q "$D/self" tla-plugin.use); v="$D/self/out/tla-verdict.json"
runs=$(grep -o '"kind":"operation","element":"Run::[A-Za-z]*","status":"translated"' "$v" 2>/dev/null | wc -l)
if [ "$rc" != 3 ] || ! grep -q '"outcome":"partial_pass"' "$v" 2>/dev/null || [ "$runs" != 5 ] || ! grep -q '"never_enabled":\[\]' "$v"; then
	fails+=("self exit=$rc translated_Run_steps=$runs $(grep -o '"outcome":"[a-z_]*"\|"never_enabled":\[[^]]*\]' "$v" 2>/dev/null | tr '\n' ' ')")
fi

# Case int: an Integer parameter with no domain is still removed with UNKNOWN_MODEL_ELEMENT.
mkdir -p "$D/int"; step_model IntParam "b : Boolean, k : Integer" "" "k" > "$D/int/m.use"
rc=$(use_q "$D/int" m.use); v="$D/int/out/tla-verdict.json"
if [ "$rc" != 3 ] || ! grep -q '"element":"Lamp::set","status":"removed","code":"UNKNOWN_MODEL_ELEMENT"' "$v" 2>/dev/null; then
	fails+=("int exit=$rc $(grep -o '"element":"Lamp::set"[^}]*' "$v" 2>/dev/null)")
fi

# Case labels: a Boolean parameter with no setting and an Integer narrowed by param_k; every Lamp_set edge carries its arguments.
mkdir -p "$D/labels"; step_model BoolParam "b : Boolean, k : Integer" ', param_k="1"' "k" > "$D/labels/m.use"
rc=$(use_q "$D/labels" m.use)
(cd "$D/labels/out" && java -cp "$T" tlc2.TLC -config BoolParam.cfg -workers 1 -metadir "$D/labels/md" -dump dot,actionlabels "$D/labels/g.dot" BoolParam.tla > tlc.txt 2>&1)
labels=$(grep -o 'label="Lamp_set[^"]*"\|label="Next"' "$D/labels/g.dot" 2>/dev/null | sort -u | tr '\n' ' ')
bare=$(grep -c 'label="Lamp_set"\|label="Next"' "$D/labels/g.dot" 2>/dev/null)
if [ "$rc" != 0 ] || [ "${bare:-0}" != 0 ] || ! grep -q 'label="Lamp_set(Lamp_1,TRUE,1)"' "$D/labels/g.dot" 2>/dev/null \
	|| ! grep -q 'label="Lamp_set(Lamp_1,FALSE,1)"' "$D/labels/g.dot"; then
	fails+=("labels exit=$rc labels=[$labels]")
fi

if [ ${#fails[@]} -eq 0 ]; then echo "PASS live"; exit 0; fi
for f in "${fails[@]}"; do echo "FAIL $f"; done; exit 1
