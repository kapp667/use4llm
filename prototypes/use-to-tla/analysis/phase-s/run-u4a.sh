#!/usr/bin/env bash
# Phase S, unit U4a: USE's either and with in a process step become PlusCal's either and with.
# The body of a step that holds them is the set of the configurations it can end in:
# either S1 | S2 end is the union of its branches, one disjunct each, an await that heads a branch
# a conjunct of its disjunct; with v in S do T end is the union of T over v \in S, as
# \E v \in S : T. The step is \E r \in Run : r # Fail. On the toy u4a/choice.use, two workers that
# take an either branch then an element of free - held, USE, the generated spec and the PlusCal
# judge u4a/Choice.tla reach the same 7 states with free = {1, 2} and the same 3 with free = {1},
# where the second step is disabled by an empty range. USE runs every sequence of two steps with
# every choice, one batch per configuration. Refused with a message: either or with outside a
# process step, and a label or goto inside a branch or a with body. Two mutant translators,
# patched in copies of the source in the out dir, change the count: one either branch dropped,
# and a with reduced to its first element.
# Usage: analysis/phase-s/run-u4a.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u4a/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutants"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
patch() { # <dir> <file> <old> <new>: old replaced by new, once, in a source file of the copy in dir
  python3 -I -c 'import sys
p, old, new = sys.argv[1:4]; s = open(p).read()
if s.count(old) != 1: sys.exit("the mutant does not apply: " + old)
open(p, "w").write(s.replace(old, new))' "$1/plugin/src/org/tzi/use/plugin/tla/$2" "$3" "$4"
}
mutant() { # <name> then (file old new) triples: a copy of the translator so patched, built into $out/<name>-use
  local n="$1"; shift
  mkdir "$out/$n-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/$n-tr/"
  while [ $# -gt 0 ]; do patch "$out/$n-tr" "$1" "$2" "$3"; shift 3; done
  cp -r "$out/use" "$out/$n-use"; rm -f "$out/$n-use/lib/plugins"/use2tla*.jar
  "$out/$n-tr/build.sh" "$out/$n-use" >"$out/$n-build.txt" 2>&1 || { tail "$out/$n-build.txt"; fail "the mutant $n does not build"; }
  cp "$out/$n-tr/build/use2tla.jar" "$out/$n-use/lib/plugins/"
}
# One either branch dropped: the first branch, the one headed by the await, is never taken.
mutant nobranch Ops.java 'b.append(b.length() == 0 ? ind' 'if (x != e.getBranches().get(0)) b.append(b.length() == 0 ? ind'
# A with reduced to its first element: v takes the least element of the range only, USE's choice 1.
mutant first Ops.java 'e + " \\in " + r + "}"' 'e + " \\in {CHOOSE y \\in " + r + " : \\A z \\in " + r + " : y <= z}}"'

usecmd() { # <model> <cmd file> <USE home>
  timeout 900 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <model> <out name> [USE home]: tlaops and TLC
  printf 'tlaops model %s\nexit\n' "$1/$3" >"$1/$3.cmd"
  (cd "$1" && usecmd "$2" "$3.cmd" "${4:-}") | grep 'tlaops:' | sed "s|$out/||g" >"$1/$3-msg.txt" || true
  [ -f "$1/$3/UseOps.tla" ] && tlc "$1/$3" UseOps UseOps.cfg tlc.txt || true
}
judge() { # <dir> <cfg>: the PlusCal judge translated and run
  mkdir -p "$1"; cp "$here/u4a/Choice.tla" "$here/u4a/$2.cfg" "$1/"
  (cd "$1" && java -cp "$tla" pcal.trans -nocfg Choice.tla >pcal.txt 2>&1) || { cat "$1/pcal.txt"; fail "Choice: pcal.trans"; }
  tlc "$1" Choice "$2.cfg" tlc.txt
}
# One configuration: <name> <free set in USE> <judge cfg> <count>.
conf() {
  local d="$out/w/$1"; mkdir -p "$d"
  sed "s/^    p.free := Set{1, 2};$/    p.free := $2;/" "$here/u4a/choice.use" >"$d/choice.use"
  grep -qF "p.free := $2;" "$d/choice.use" || fail "$1: the free set was not set"
  gen "$d" choice.use gen
  grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$1: the toy has refused rows"; }
  grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "$1: TLC on the generated spec"; }
  grep -q '^  \\E r \\in x.r :$' "$d/gen/UseOps.tla" || fail "$1: the step is not \\E r \\in Run"
  grep -q ') \\cup ($' "$d/gen/UseOps.tla" || fail "$1: either is not a union of its branches"
  grep -qE '^ +[a-z]_[0-9]+ \\in r_[0-9]+\}' "$d/gen/UseOps.tla" || fail "$1: with is not a union over its range"
  judge "$d/judge" "$3"
  grep -q 'No error has been found' "$d/judge/tlc.txt" || { tail -20 "$d/judge/tlc.txt"; fail "$1: TLC on the judge"; }
  local n; n="$(proj cmds "$d/schedules.cmd")"
  (cd "$d" && usecmd choice.use schedules.cmd) >"$d/use.txt"
  jv="$(proj tlc "$d/judge/graph.dump")"; gv="$(proj tlc "$d/gen/graph.dump")"; uv="$(proj use "$d/use.txt")"
  [ "$(echo "$jv" | wc -w)" = "$4" ] || fail "$1: the judge reaches $(echo "$jv" | wc -w) states, not $4: {$jv}"
  [ "$gv" = "$jv" ] || fail "$1: the generated spec reaches {$gv}, the judge {$jv}"
  [ "$uv" = "$jv" ] || fail "$1: USE reaches {$uv}, the judge {$jv}"
  echo "  $1: $(head -1 "$d/gen-msg.txt")"
  echo "  $1: $n step sequences in one USE run, $(grep -c 'the chosen branch is disabled' "$d/use.txt" || true) disabled branches, $(grep -c 'is empty: the step is disabled' "$d/use.txt" || true) empty ranges"
  echo "  $1: USE, the generated spec and the judge reach the same $4 states {$jv}"
}

echo "== 2. free = {1, 2}: 7 states"
conf two 'Set{1, 2}' Choice 7
two="$jv"
echo "== 3. free = {1}: 3 states, the second step disabled by an empty range"
conf one 'Set{1}' ChoiceOne 3
grep -q 'is empty: the step is disabled' "$out/w/one/use.txt" || fail "one: USE never disables a step by an empty range"

echo "== 4. refused with a message: either outside a process step, a label or a goto inside either"
d="$out/w/refuse"; mkdir -p "$d"
sed 's/^    p.x := 0;$/    either p.x := 0 | p.x := 1 end;/' "$here/u4a/choice.use" >"$d/outside.use"
gen "$d" outside.use gen1
grep -q 'refused: either or with outside a process step: World::setup' "$d/gen1-msg.txt" || { cat "$d/gen1-msg.txt"; fail "outside: no refusal message"; }
[ ! -f "$d/gen1/UseOps.tla" ] || fail "outside: a spec was written"
echo "  outside: $(head -1 "$d/gen1-msg.txt")"
for k in label goto; do
  if [ $k = label ]; then r='| label B: self.p.x := self.p.x + 2 end;'; else r='| self.p.x := self.p.x + 2; goto A end;'; fi
  sed "s/| self.p.x := self.p.x + 2 end;/$r/" "$here/u4a/choice.use" >"$d/$k.use"
  grep -qF "$r" "$d/$k.use" || fail "$k: the branch was not changed"
  gen "$d" "$k.use" "gen-$k"
  grep -q 'split refused Worker::run: a label or goto inside either or with is not translated' "$d/gen-$k-msg.txt" || { cat "$d/gen-$k-msg.txt"; fail "$k: no refusal message"; }
  [ ! -f "$d/gen-$k/UseOps.tla" ] || fail "$k: a spec was written"
  echo "  $k in a branch: $(head -1 "$d/gen-$k-msg.txt")"
done

echo "== 5. the broken variants"
d="$out/w/two"
gen "$d" choice.use gen-nobranch "$out/nobranch-use"
mv="$(proj tlc "$d/gen-nobranch/graph.dump")"
[ -n "$mv" ] && [ "$(echo "$mv" | wc -w)" != "$(echo "$two" | wc -w)" ] || fail "the dropped-branch mutant reaches as many states as the judge: {$mv}"
echo "  either branch dropped: $(echo "$mv" | wc -w) states {$mv}; judge 7. The comparison fails"
gen "$d" choice.use gen-first "$out/first-use"
mv="$(proj tlc "$d/gen-first/graph.dump")"
[ -n "$mv" ] && [ "$(echo "$mv" | wc -w)" != "$(echo "$two" | wc -w)" ] || fail "the first-element mutant reaches as many states as the judge: {$mv}"
echo "  with reduced to its first element: $(echo "$mv" | wc -w) states {$mv}; judge 7. The comparison fails"
echo "U4a OK"
