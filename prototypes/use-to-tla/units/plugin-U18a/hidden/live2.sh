#!/usr/bin/env bash
# Public journey: .claude/skills/verify-tla-plugin-slice/slice_check.py
# U18a hidden live check, round 2. Usage: live2.sh USE_HOME TLC_JAR SCRATCH, absolute paths, run from the root of a
# checkout (REPO overrides it). Builds nothing. Runs the cases of live.sh next to it, then two more:
#   order: the step operator lists its formals in declaration order, and the TLC edge Lamp_put(Lamp_1,TRUE,FALSE)
#          leads where USE's !Lamp_1.put(true, false) leads (on = true).
#   undef: a Boolean parameter with no setting has the domain {FALSE, TRUE, Undef}, and the invariant that USE's check
#          fails after put(null) is reported violated.
# Prints "PASS live2" or one "FAIL <case>" line per failing case. Exit 0 on PASS, 1 otherwise.
set -u
H=$1; T=$2; D=$3; REPO=${REPO:-$PWD}
rm -rf "$D"; mkdir -p "$D"
fails=()
(cd "$REPO" && bash "$(dirname "$0")/live.sh" "$H" "$T" "$D/live") > "$D/live.txt" 2>&1 || fails+=("live: $(tr '\n' ' ' < "$D/live.txt")")
use_q() { # use_q DIR MODEL: tla -check under -q in DIR, prints the exit code
	printf 'tla -check -tlc %s out\nexit\n' "$T" > "$1/script.cmd"
	(cd "$1" && timeout 600 java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q "$2" script.cmd > run.txt 2>&1; echo $?)
}
use_on() { # use_on DIR MODEL ARGS: Lamp_1.on after !new Lamp and !Lamp_1.put(ARGS), as USE prints it
	printf "!new Lamp('Lamp_1')\n!Lamp_1.put(%s)\n?Lamp_1.on\ncheck\nexit\n" "$3" > "$1/u.cmd"
	(cd "$1" && timeout 120 java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr "$2" u.cmd 2>&1 | grep -E '^-> |invariant')
}

# Case order. Declaration order x, a differs from alphabetical order a, x.
mkdir -p "$D/order"; cat > "$D/order/q.use" <<'M'
@tla(invariants="every-state")
model Q

@tla(objects="1", step="new")
class Lamp
attributes
  on : Boolean init: false
  n : Integer init: 0
operations
  @tla(step="call")
  put(x : Boolean, a : Boolean)
  begin
    self.on := x;
    self.n := self.n + 1
  end
  pre below: self.n < 1
end
M
rc=$(use_q "$D/order" q.use); tla="$D/order/out/Q.tla"
(cd "$D/order/out" && timeout 600 java -cp "$T" tlc2.TLC -config Q.cfg -workers 1 -metadir "$D/order/md" -dump dot,actionlabels "$D/order/g.dot" Q.tla > tlc.txt 2>&1)
tlc_on=$(python3 -I - "$D/order/g.dot" <<'P'
import re, sys
d = open(sys.argv[1]).read()
nodes = dict(re.findall(r'^(-?\d+) \[label="((?:[^"\\]|\\.)*)"', d, re.M))
edges = re.findall(r'^(-?\d+) -> (-?\d+) \[label="((?:[^"\\]|\\.)*)"', d, re.M)
born = {b for a, b, l in edges if l == "Lamp_new"}
hit = [nodes[b] for a, b, l in edges if a in born and l == "Lamp_put(Lamp_1,TRUE,FALSE)"]
print(re.search(r"Lamp_on = \(Lamp_1 :> (\w+)\)", hit[0]).group(1) if hit else "no-edge")
P
)
use_on_val=$(use_on "$D/order" q.use "true, false" | head -1)
if [ "$rc" != 0 ] || ! grep -q '^Lamp_put(self, p__x, p__a) ==' "$tla" 2>/dev/null || [ "$tlc_on" != TRUE ] || [ "$use_on_val" != "-> true : Boolean" ]; then
	fails+=("order exit=$rc formals=[$(grep -o '^Lamp_put([^)]*)' "$tla" 2>/dev/null)] tlc_on_after_TRUE,FALSE=$tlc_on use=[$use_on_val]")
fi

# Case undef. The judge is USE: put(null) leaves on undefined and check fails the invariant.
mkdir -p "$D/undef"; cat > "$D/undef/u.use" <<'M'
@tla(invariants="every-state")
model U

@tla(objects="1", step="new")
class Lamp
attributes
  on : Boolean init: false
operations
  @tla(step="call")
  put(x : Boolean)
  begin
    self.on := x
  end
end

constraints
context Lamp
  inv defined: self.on = true or self.on = false
M
use_fail=$(use_on "$D/undef" u.use null | grep -c '1 failure')
rc=$(use_q "$D/undef" u.use); v="$D/undef/out/tla-verdict.json"
if [ "$use_fail" != 1 ] || [ "$rc" = 0 ] || ! grep -q '"outcome":"invariant_violated"' "$v" 2>/dev/null \
	|| ! grep -q 'p__x \\in {FALSE, TRUE, Undef}' "$D/undef/out/U.tla" 2>/dev/null; then
	fails+=("undef exit=$rc use_check_failures=$use_fail $(grep -o '"outcome":"[a-z_]*"' "$v" 2>/dev/null) domain=[$(grep -o 'p__x \\in {[^}]*}' "$D/undef/out/U.tla" 2>/dev/null | head -1)]")
fi

if [ ${#fails[@]} -eq 0 ]; then echo "PASS live2"; exit 0; fi
for f in "${fails[@]}"; do echo "FAIL $f"; done; exit 1
