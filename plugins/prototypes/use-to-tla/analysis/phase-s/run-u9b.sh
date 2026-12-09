#!/usr/bin/env bash
# Phase S, unit U9b: inside a process step, a call to an operation that holds a label is a PlusCal
# procedure. The process class gets the procedure's frame (receiver, parameters, locals) and
# stack, a sequence of records [pc, procedure]; the call fills the frame, pushes the return
# label and moves pc to the procedure's first label; each label of the procedure is one action on
# self; the end of the body pops the record and sets pc to the return label. On two toys, a lock
# taken, an add and a release through procedures (u9b/proc.use) and the add alone (u9b/procrace.use),
# USE, the generated spec and the PlusCal judges u9b/Proc.tla and u9b/ProcRace.tla (from
# pcal.trans) reach the same states under the comparison rule of the U9b spec: pc and the
# procedure on top of the stack of each process and the lock's attributes, with the frame of add
# while add is open (the judge and the generated spec; USE does not show it). USE runs every
# interleaving of the steps of the two processes, one batch per toy. ProcRace reaches n = 1 with
# both done in all three, Proc never does. Three mutant translators, patched in copies of the
# source in the out dir, fail the comparison: the callee's labels cut no step (U9a's reading of a
# callee), one stack shared by both processes, and a return that ends the process instead of
# running the caller on to its next label. Refused with a message: a recursive procedure, directly
# or through another, a procedure with a result type, a procedure whose body does not start with a
# label, a call that no label follows (rule 18), the same in an if a run may not take (rule 19,
# use4llm#40), and a call that ends a procedure's body.
# Usage: analysis/phase-s/run-u9b.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u9b/project.py" "$@"; }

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
# Inline: the callee's labels cut no step, as U9a ran a callee whole inside the caller's step.
mutant inline Split.java 'else if (x instanceof Jump j && invented.contains(j.label())) {' \
  'else if (x instanceof Jump j && (invented.contains(j.label()) || procs.containsKey(op) && !j.label().equals(DONE))) {'
# One stack: every process reads and writes the stack of the first process.
mutant onestack Translator.java '+ quote(at.owner().name() + "::" + at.name()) + "][" + o + "])";' \
  '+ quote(at.owner().name() + "::" + at.name()) + "][" + (at.name().equals("stack") ? "O_Inc1" : o) + "])";' \
  Ops.java '" EXCEPT !.s.att[" + q(key) + "][" + o + "] = " + v + "]";' \
  '" EXCEPT !.s.att[" + q(key) + "][" + (key.equals("Inc::stack") ? "O_Inc1" : o) + "] = " + v + "]";'
# Return ends the process: the caller does not run on to its next label.
mutant noreturn Split.java '"self.pc := self.stack->first().pc;' '"self.pc := '"'"'done'"'"';'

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
same() { # <what> <file a> <file b>: the two state sets are equal
  cmp -s "$2" "$3" || { echo "  $2: $(wc -w <"$2") states, $3: $(wc -w <"$3") states"; fail "$1"; }
}

echo "== 2. the judges: pcal.trans, then TLC"
declare -A J=([proc]=Proc [procrace]=ProcRace) N=([proc]=39 [procrace]=19)
for m in proc procrace; do
  j="$out/w/$m/judge"; mkdir -p "$j"; cp "$here/u9b/${J[$m]}.tla" "$j/"; cp "$here/u9b/Judge.cfg" "$j/${J[$m]}.cfg"
  (cd "$j" && java -cp "$tla" pcal.trans -nocfg "${J[$m]}.tla" >pcal.txt 2>&1) || fail "${J[$m]}: pcal.trans"
  tlc "$j" "${J[$m]}" "${J[$m]}.cfg" tlc.txt
  grep -q 'No error has been found' "$j/tlc.txt" || { tail -20 "$j/tlc.txt"; fail "${J[$m]}: TLC on the judge"; }
  grep -q " ${N[$m]} distinct states found" "$j/tlc.txt" || fail "${J[$m]}: not ${N[$m]} distinct states"
  proj tlc "$m" "$j/graph.dump" >"$out/w/$m/judge.st"; proj tlc "$m" "$j/graph.dump" nolocal >"$out/w/$m/judge-nolocal.st"
  echo "  ${J[$m]}: ${N[$m]} distinct states, $(wc -w <"$out/w/$m/judge.st") projected"
done

echo "== 3. the generated spec: 0 refused, SANY and TLC accept it, and it reaches the judge's states, frames included"
for m in proc procrace; do
  d="$out/w/$m"; cp "$here/u9b/$m.use" "$d/"; gen "$d" "$d/$m.use" gen
  grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$m: the toy has refused rows"; }
  grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "$m: TLC on the generated spec"; }
  proj tlc "$m" "$d/gen/graph.dump" >"$d/gen.st"; proj tlc "$m" "$d/gen/graph.dump" nolocal >"$d/gen-nolocal.st"
  same "$m: the generated spec and the judge reach different states" "$d/gen.st" "$d/judge.st"
  echo "  $m: $(grep -o '[0-9]* distinct states found' "$d/gen/tlc.txt"), projected $(wc -w <"$d/gen.st"), equal to the judge"
done

echo "== 4. USE: every interleaving of the two processes' steps, one batch per toy"
for m in proc procrace; do
  d="$out/w/$m"; echo "  $m: $(proj cmds "$m" "$d/all.cmd") interleavings"
  usecmd "$d/$m.use" "$d/all.cmd" >"$d/use.txt"; proj use "$m" "$d/use.txt" >"$d/use.st"
  same "$m: USE and the generated spec reach different states" "$d/use.st" "$d/gen-nolocal.st"
  same "$m: USE and the judge reach different states" "$d/use.st" "$d/judge-nolocal.st"
  echo "  $m: USE reaches $(wc -w <"$d/use.st") states, equal to the generated spec and the judge without frames"
done
grep -q 'Process Inc2 blocked at await self.free in Lock::acquire.' "$out/w/proc/use.txt" || fail "proc: USE never blocks inside acquire"

echo "== 5. the lost update: ProcRace reaches n = 1 with both done, Proc never does"
for f in use gen judge; do
  grep -qw '1,Done,-,Done,-' "$out/w/procrace/$f.st" || fail "procrace: $f does not reach n = 1 with both done"
  grep -Eq '(^| )[^2][0-9]*,(true|false),Done,-,Done,-' "$out/w/proc/$f.st" && fail "proc: $f reaches both done with n other than 2"
  grep -qw '2,true,Done,-,Done,-' "$out/w/proc/$f.st" || fail "proc: $f does not reach both done with n = 2"
done
echo "  procrace: n = 1 with both done in USE, the generated spec and the judge; proc: both done only with n = 2"

echo "== 6. mutants: each fails the comparison with the judge"
for mm in "inline procrace" "onestack proc" "noreturn proc"; do
  set -- $mm; d="$out/w/$2"
  gen "$d" "$d/$2.use" "gen-$1" "$out/$1-use"
  grep -q 'No error has been found\|distinct states found' "$d/gen-$1/tlc.txt" || { tail "$d/gen-$1/tlc.txt"; fail "mutant $1: no state graph"; }
  proj tlc "$2" "$d/gen-$1/graph.dump" >"$d/gen-$1.st"
  cmp -s "$d/gen-$1.st" "$d/judge.st" && fail "mutant $1 reaches the judge's states"
  echo "  $1 on $2: $(wc -w <"$d/gen-$1.st") projected states, the judge has $(wc -w <"$d/judge.st"): the case fails"
done
grep -qw '1,Done,-,Done,-' "$out/w/procrace/gen-inline.st" && fail "mutant inline still reaches the lost update"
echo "  inline: no lost update"

echo "== 7. refused with a message"
d="$out/w/refuse"; mkdir -p "$d"
toy() { # <name> <Lock operations> <process body>: a toy with one Inc process, written to $d/<name>.use
  cat >"$d/$1.use" <<T
@tla(init="World::setup")
model R
@tla(objects="1")
class World
operations
  setup()
  begin
    declare l : Lock, p : Inc;
    l := new Lock;
    l.n := 0;
    p := new Inc;
    p.l := l
  end
end
@tla(objects="1")
class Lock
attributes
  n : Integer
operations
$2
end
@tla(objects="1")
class Inc
attributes
  l : Lock
operations
  process run()
  begin
    $3
  end
end
T
}
add='  add()
  begin
    label A: self.n := self.n + 1
  end'
toy rec '  rec()
  begin
    label R: self.rec()
  end' 'label S: self.l.rec()'
toy mutual '  a()
  begin
    label A1: self.b()
  end
  b()
  begin
    label B1: self.a()
  end' 'label S: self.l.a()'
toy result '  f() : Integer
  begin
    label F: result := 1
  end' 'label S: self.l.n := self.l.f()'
toy late '  late()
  begin
    self.n := 1;
    label L: self.n := 2
  end' 'label S: self.l.late()'
toy rule18 "$add" 'label S: self.l.add();
    self.l.n := 5'
toy rule19 "$add" 'label S: if self.l.n > 0 then self.l.add() end;
    self.l.n := 5'
toy tail "$add
  outer()
  begin
    label O: self.add()
  end" 'label S: self.l.outer()'
while IFS='|' read -r name msg; do
  gen "$d" "$d/$name.use" "$name"
  grep -qF "$msg" "$d/$name-msg.txt" || { cat "$d/$name-msg.txt"; fail "$name: no refusal message"; }
  echo "  $name: $msg"
done <<'M'
rec|split refused Lock::rec: it calls itself, directly or through other procedures; a recursive procedure is not translated
mutual|split refused Lock::a: it calls itself, directly or through other procedures; a recursive procedure is not translated
result|split refused Lock::f: it holds a label and has a result type, and a procedure returns no value
late|split refused Lock::late: the body of a procedure must start with a label
rule18|split refused Inc::run: the procedure call `self.l.add()' is followed by no label, goto, end of a loop turn or end of the body
rule19|split refused Inc::run: the procedure call `self.l.add()' is followed by no label, goto, end of a loop turn or end of the body
tail|split refused Lock::outer: the procedure call `self.add()' ends the procedure's body (a tail call), which is not translated
M

echo "== 8. a call on an undefined receiver: the step fails and the process stays at its label"
toy nul "$add" 'label S: self.l.add();
    goto T;
    label T: self.l.n := 7'
sed -i '/p.l := l/d' "$d/nul.use"
gen "$d" "$d/nul.use" nul
grep -q ' 0 refused' "$d/nul-msg.txt" || { cat "$d/nul-msg.txt"; fail "nul: the toy has refused rows"; }
grep -q 'No error has been found' "$d/nul/tlc.txt" || { tail -20 "$d/nul/tlc.txt"; fail "nul: TLC on the generated spec"; }
grep -q ' 1 distinct states found' "$d/nul/tlc.txt" || { grep 'distinct states' "$d/nul/tlc.txt"; fail "nul: the generated spec leaves the label S"; }
printf '!create w : World\n!w.setup()\nstep Inc1\nstep Inc1\n' >"$d/nul-use.cmd"
usecmd "$d/nul.use" "$d/nul-use.cmd" >"$d/nul-use.txt"
[ "$(grep -c 'self.l. is undefined. The step of Inc1 is undone.' "$d/nul-use.txt")" = 2 ] \
  || { cat "$d/nul-use.txt"; fail "nul: USE does not undo the step"; }
echo "  nul: USE undoes each step of Inc1, and the generated spec has 1 state, at S"

echo "ALL U9b CHECKS PASS"
