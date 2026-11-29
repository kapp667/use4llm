#!/usr/bin/env bash
# Phase S, unit U2: model constants and assume. The translator writes CONSTANTS N, K and ASSUME
# Name == expr, and puts the values of the shell's constants command in the cfg. With values that
# satisfy every assume, TLC's verdict on an invariant that reads N and K must be USE's check
# verdict for the same values; with values that break an assume, TLC must report the assumption
# false where USE refuses the constants command naming it. The hand-written judge u2/Judge.tla is
# TLA+ with CONSTANT and ASSUME. A mutant translator, patched in a copy of the source in the out
# dir, that drops the ASSUME must make TLC miss the false assumption.
# Usage: analysis/phase-s/run-u2.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; inv="$here/../tla-inventory"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }

echo "== 1. the probe: tlaops, SANY, TLC (probe.sh builds the USE home and the translator, and checks every inventory row)"
"$inv/probe.sh" "$out/probe" >"$out/probe.txt" 2>&1 || { tail -20 "$out/probe.txt"; fail "probe.sh"; }
use="$out/probe/use"
grep -q ' 0 refused' "$out/probe/work/constants/msg.txt" || fail "the constants probe has refusals"
grep -q 'No error has been found' "$out/probe/gen/constants/tlc.txt" || fail "TLC on the generated constants probe"
g="$out/probe/gen/constants"
grep -q '^CONSTANTS N, K$' "$g/UseOps.tla" || fail "the generated spec declares no CONSTANTS N, K"
grep -q '^ASSUME Positive == ' "$g/UseOps.tla" || fail "the generated spec holds no ASSUME Positive"
grep -q '^CONSTANT N = 3$' "$g/UseOps.cfg" && grep -q '^CONSTANT K = {1, 2}$' "$g/UseOps.cfg" || fail "the cfg does not value N and K"
echo "  constants probe: $(sed "s|$out/||g" "$out/probe/work/constants/msg.txt" | head -1); cfg: N = 3, K = {1, 2}; TLC: no error"

# The mutant: a copy of the translator source in which the assumptions are not written.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Ops.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "model.assumptions().entrySet()) {\n"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, old + "\t\t\tif (true) break; // mutant: the assumptions are dropped\n"))
PY
cp -r "$use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"

usecmd() { # <model> <cmd file> [USE home]
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
# One case: <name> <N> <K as a USE set> <K as a TLA+ set> <ticks>. USE runs the constants line, then ticks
# the counter and checks the invariant after each tick. tlaops and the judge get the same values.
case_dir() {
  local d="$out/w/$1"; mkdir -p "$d"; cp "$inv/probes/constants.use" "$d/c.use"
  { printf 'constants N = %s, K = %s\n!create c : Counter\ncheck\n' "$2" "$3"; for _ in $(seq "$5"); do printf '!c.tick()\ncheck\n'; done; printf '?c.n\nexit\n'; } >"$d/use.cmd"
  (cd "$d" && usecmd c.use use.cmd) >"$d/use.txt"
  for h in "" mut; do
    local gd="gen${h:+-$h}"
    { printf 'constants N = %s, K = %s\n' "$2" "$3"; printf 'tlaops model %s\nexit\n' "$d/$gd"; } >"$d/$gd.cmd"
    (cd "$d" && usecmd c.use "$gd.cmd" "${h:+$out/mut-use}") | grep 'tlaops:' | sed "s|$out/||g" >"$d/$gd-msg.txt" || true
    [ -f "$d/$gd/UseOps.tla" ] && tlc "$d/$gd" UseOps UseOps.cfg tlc.txt
  done
  local j="$d/judge"; mkdir -p "$j"; cp "$here/u2/Judge.tla" "$j/"
  printf 'SPECIFICATION Spec\nINVARIANT Listed\nCONSTANT N = %s\nCONSTANT K = %s\nCHECK_DEADLOCK FALSE\n' "$2" "$4" >"$j/Judge.cfg"
  tlc "$j" Judge Judge.cfg tlc.txt
}
case_dir hold 3 'Set{1, 2}' '{1, 2}' 3
case_dir viol 4 'Set{1, 2}' '{1, 2}' 4

echo "== 2. values that satisfy every assume: TLC and USE agree on the invariant"
w="$out/w/hold"
grep -q 'Error' "$w/use.txt" && { cat "$w/use.txt"; fail "USE reports an error"; }
grep -q 'FAILED' "$w/use.txt" && { cat "$w/use.txt"; fail "USE: the invariant fails"; }
grep -q -- '-> 3 : Integer' "$w/use.txt" || { cat "$w/use.txt"; fail "USE: n is not 3 after three ticks"; }
grep -q 'No error has been found' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC reports an error on the generated spec"; }
grep -q 'No error has been found' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC reports an error on the judge"; }
echo "  N = 3, K = {1, 2}: USE check OK after each tick; generated spec and judge: TLC finds no error"

echo "== 3. other values, same spec: N = 4 makes the invariant fail at n = 3 in USE, the generated spec and the judge"
w="$out/w/viol"
cmp -s "$out/w/hold/gen/UseOps.tla" "$w/gen/UseOps.tla" || fail "the spec depends on the values"
grep -q "Counter::Listed': FAILED" "$w/use.txt" || { cat "$w/use.txt"; fail "USE does not fail the invariant"; }
grep -q 'Invariant Inv_Counter_Listed is violated' "$w/gen/tlc.txt" || { tail -30 "$w/gen/tlc.txt"; fail "TLC does not violate the invariant of the generated spec"; }
grep -q 'Invariant Listed is violated' "$w/judge/tlc.txt" || { tail -30 "$w/judge/tlc.txt"; fail "TLC does not violate the judge's invariant"; }
last() { awk '/^State [0-9]+:/{buf=""} {buf=buf $0 "\n"} END{printf "%s", buf}' "$1"; }
last "$w/gen/tlc.txt" | grep -q '"Counter::n" :> (O_Counter1 :> 3)' || fail "the generated trace does not end with n = 3"
last "$w/judge/tlc.txt" | grep -q '^n = 3$' || fail "the judge trace does not end with n = 3"
echo "  USE: FAILED with n = 3. TLC: the invariant is violated with n = 3, in the generated spec and the judge"

echo "== 4. values that break an assume: USE refuses the constants command, TLC reports the assumption false"
n=0
for c in "Positive|0|Set{}|{}" "InRange|2|Set{1, 5}|{1, 5}"; do
  IFS='|' read -r name nv kv tkv <<<"$c"; d="$out/w/bad-$name"; mkdir -p "$d"; cp "$inv/probes/constants.use" "$d/c.use"
  printf 'constants N = %s, K = %s\n?1\nexit\n' "$nv" "$kv" >"$d/use.cmd"; (cd "$d" && usecmd c.use use.cmd) >"$d/use.txt"
  grep -q "Error: Assumption \`$name' is false" "$d/use.txt" || { cat "$d/use.txt"; fail "USE does not refuse the constants naming $name"; }
  grep -q -- '-> 1 : Integer' "$d/use.txt" && fail "USE runs after the refused constants"
  # the generated spec of the satisfying values, with the broken values in the cfg
  for h in "" mut; do
    s="$out/w/hold/gen${h:+-$h}"; t="$d/gen${h:+-$h}"; mkdir -p "$t"; cp "$s/UseOps.tla" "$t/"
    sed -e "s/^CONSTANT N = .*/CONSTANT N = $nv/" -e "s/^CONSTANT K = .*/CONSTANT K = $tkv/" "$s/UseOps.cfg" >"$t/UseOps.cfg"
    tlc "$t" UseOps UseOps.cfg tlc.txt
  done
  j="$d/judge"; mkdir -p "$j"; cp "$here/u2/Judge.tla" "$j/"
  printf 'SPECIFICATION Spec\nINVARIANT Listed\nCONSTANT N = %s\nCONSTANT K = %s\nCHECK_DEADLOCK FALSE\n' "$nv" "$tkv" >"$j/Judge.cfg"; tlc "$j" Judge Judge.cfg tlc.txt
  ln="$(grep -n "^ASSUME $name == " "$d/gen/UseOps.tla" | cut -d: -f1)"
  grep -q "Assumption line $ln, col .* of module UseOps is false" "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "TLC does not report assumption $name false"; }
  grep -q "Assumption line .* of module Judge is false" "$j/tlc.txt" || { tail -20 "$j/tlc.txt"; fail "TLC does not report the judge's assumption false"; }
  grep -q 'states generated' "$d/gen/tlc.txt" && fail "TLC explored states with a false assumption"
  echo "  $name (N = $nv, K = $kv): USE: Assumption \`$name' is false. TLC: Assumption line $ln of the generated spec is false, and the judge's too"
  n=$((n+1))
done

echo "== 5. the broken variant: a translator that drops the ASSUME misses the false assumption"
for name in Positive InRange; do
  d="$out/w/bad-$name"
  grep -q '^ASSUME' "$d/gen-mut/UseOps.tla" && fail "the mutant spec still holds an ASSUME"
  grep -q 'Assumption' "$d/gen-mut/tlc.txt" && { tail -10 "$d/gen-mut/tlc.txt"; fail "the mutant spec reports the assumption"; }
  grep -q 'Assumption line .* is false' "$d/judge/tlc.txt" || fail "the judge does not fail on $name"
  echo "  mutant, $name: TLC does not report the false assumption that USE refuses and the judge reports, so the mutant fails the judge"
done
echo "== 6. a model with constants and no values is refused, never written with a guess (USE admits only types the cfg holds)"
d="$out/w/novalues"; mkdir -p "$d"; cp "$inv/probes/constants.use" "$d/c.use"
printf 'tlaops model %s\nexit\n' "$d/gen" >"$d/use.cmd"; (cd "$d" && usecmd c.use use.cmd) >"$d/use.txt"
grep -q 'tlaops: the model constants N, K have no values' "$d/use.txt" || { cat "$d/use.txt"; fail "tlaops does not refuse a model with constants and no values"; }
[ -f "$d/gen/UseOps.tla" ] && fail "tlaops wrote a spec without values"
echo "  tlaops before the constants command: refused with a message, no spec written"
echo "U2 OK"
