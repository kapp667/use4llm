#!/usr/bin/env bash
# Phase S, unit S6: a real-time bound written in USE as a clock attribute, a tick operation and
# an invariant, judged by TLC as a hand-written TLA+ clock spec is. No translator change.
# Usage: analysis/phase-s/run-s6.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh.
# Checks: 1 the probe translates with 0 refusals, SANY and TLC accept it (probe.sh builds the USE home
# and the translator into <out dir>/probe); 2 the hand-written judge and the generated spec agree with
# USE; 3 the broken variant (bound 2) is a violation in USE, in the generated spec and in the judge.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
inv="$here/../tla-inventory"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }

echo "== 1. the probe: tlaops, SANY, TLC (probe.sh, which also checks every inventory row)"
"$inv/probe.sh" "$out/probe" >"$out/probe.txt" 2>&1 || { tail -20 "$out/probe.txt"; fail "probe.sh"; }
use="$out/probe/use"; gen="$out/probe/gen/clock"
grep -q ' 0 refused' "$out/probe/work/clock/msg.txt" || fail "clock probe has refusals"
grep -q 'No error has been found' "$gen/tlc.txt" || fail "TLC on the generated spec"
echo "  clock: $(cat "$out/probe/work/clock/msg.txt" | sed "s|$out/||g"); TLC: no error"

tlc() { # <dir> <module> <cfg>
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -metadir st -config "$3" "$2" </dev/null 2>&1) || true
}
# USE: three ticks, then check, for the model with bound $2 (the probe model has 3).
use_check() { # <model file> <label>
  local d="$out/use-$2"; mkdir -p "$d"; cp "$1" "$d/clock.use"
  printf '!new Clock('"'"'c'"'"')\n!c.tick()\n!c.tick()\n!c.tick()\ncheck\nexit\n' >"$d/cmd"
  (cd "$d" && timeout 300 java -Djava.awt.headless=true -jar "$use/lib/use-gui.jar" -nogui -nr clock.use cmd </dev/null 2>&1) \
    | grep -v '^Picked up' >"$d/use.txt" || true
}

echo "== 2. USE, the generated spec and the judge on bound 3"
use_check "$here/../tla-inventory/probes/clock.use" ok
grep -q 'checked 1 invariant in .*, 0 failures' "$out/use-ok/use.txt" || { cat "$out/use-ok/use.txt"; fail "USE does not hold the bound 3"; }
echo "  USE: bound 3 holds after three ticks"
mkdir -p "$out/judge-ok"; cp "$here/s6/Judge.tla" "$here/s6/Judge.cfg" "$out/judge-ok/"
tlc "$out/judge-ok" Judge Judge.cfg >"$out/judge-ok/tlc.txt"
grep -q 'No error has been found' "$out/judge-ok/tlc.txt" || fail "judge on bound 3"
echo "  judge: no error"
g="$(grep -o '[0-9]* distinct states found' "$gen/tlc.txt")"; j="$(grep -o '[0-9]* distinct states found' "$out/judge-ok/tlc.txt")"
echo "  distinct states, generated spec: ${g%% *}; judge: ${j%% *} (the generated spec adds the object-creation step)"

echo "== 3. broken variant, bound 2: a violation in USE, in the generated spec and in the judge"
mkdir -p "$out/mut"; sed 's/self.now <= 3/self.now <= 2/' "$here/../tla-inventory/probes/clock.use" >"$out/mut/clock.use"
cmp -s "$out/mut/clock.use" "$here/../tla-inventory/probes/clock.use" && fail "the mutant equals the probe"
use_check "$out/mut/clock.use" bad
grep -q 'checked 1 invariant in .*, 1 failure' "$out/use-bad/use.txt" || { cat "$out/use-bad/use.txt"; fail "USE does not reject bound 2"; }
echo "  USE: bound 2 fails after three ticks"
printf 'tlaops model %s\nexit\n' "$out/mut/gen" >"$out/mut/gen.cmd"
(cd "$out/mut" && timeout 300 java -Djava.awt.headless=true -jar "$use/lib/use-gui.jar" -nogui -nr clock.use gen.cmd </dev/null 2>&1) >"$out/mut/use.txt" || true
tlc "$out/mut/gen" UseOps UseOps.cfg >"$out/mut/tlc.txt"
grep -q 'Invariant Inv_Clock_deadline is violated' "$out/mut/tlc.txt" || fail "TLC accepts the generated spec of bound 2"
echo "  generated spec: Inv_Clock_deadline violated"
mkdir -p "$out/judge-bad"; sed 's/now <= 3/now <= 2/' "$here/s6/Judge.tla" >"$out/judge-bad/Judge.tla"; cp "$here/s6/Judge.cfg" "$out/judge-bad/"
tlc "$out/judge-bad" Judge Judge.cfg >"$out/judge-bad/tlc.txt"
grep -q 'Invariant Deadline is violated' "$out/judge-bad/tlc.txt" || fail "judge accepts bound 2"
echo "  judge: Deadline violated"
echo "S6 OK"
