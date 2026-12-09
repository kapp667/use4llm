#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, tests skipped), runs the hidden end-to-end
# cases of unit U2 (model constants and `assume`) and prints PASS/FAIL per case, then ALL PASS or SOME FAIL.
# The control cases (names ending in "(control)") pass on a USE without constants.
WT=$(cd "$1" && pwd) || exit 2
HERE=$(cd "$(dirname "$0")" && pwd)/cases
H=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0
T=$(mktemp -d)
FAILED=0

(cd "$WT" && mvn -q -B -o -pl use-core,use-gui -am package -DskipTests > "$T/build.log" 2>&1)
rm -f "$WT/docs/archunit-results/cycles-current-failure-report.txt"
JAR=$WT/use-gui/target/use-gui.jar
if [ ! -f "$JAR" ]; then echo "FAIL build (no $JAR, see $T/build.log)"; echo "SOME FAIL"; exit 1; fi

# run <model> <cmd> <out>: transcript of the real shell, stdin closed, stable flags
run() {
  java -jar "$JAR" -H=$H -nogui -nr -t "$HERE/$1" "$HERE/$2" < /dev/null 2>&1 | grep -v "^Picked up" > "$T/$3"
  echo "exit=${PIPESTATUS[0]}" >> "$T/$3"
}
has()  { grep -qF -- "$2" "$T/$1"; }
hasi() { grep -qiE -- "$2" "$T/$1"; }
verdict() {  # verdict <case> <0 if it passes>
  if [ "$2" -eq 0 ]; then echo "PASS $1"; else echo "FAIL $1"; FAILED=1; fi
}

# 1. constants of String, Set(Integer) and Boolean read in an invariant, an operation and a derived value
run h1.use h1.cmd h1.out
ok=1
has h1.out "-> 2 : Integer" && has h1.out "-> 6 : Integer" && has h1.out "-> 'hi!' : String" \
  && has h1.out "-> 3 : Integer" && has h1.out "Box::inP': OK" && has h1.out "Box::inP': FAILED" && ok=0
verdict "constants of three types read in invariant and operations" $ok

# 2. a constant cannot be assigned: an error line naming N, and N keeps its value
run h2.use h2.cmd h2.out
ok=1
has h2.out "-> 3 : Integer" && has h2.out "-> 4 : Integer" && ! has h2.out "-> 8 : Integer" \
  && grep -A1 -F '!N := 8' "$T/h2.out" | grep -E "^(Error:|<input>:[0-9]+:[0-9]+:)" | grep -qE "N" \
  && grep -A1 -F '!N := 8' "$T/h2.out" | grep -qiE "constant" && ok=0
verdict "assignment to a constant is refused and N keeps its value" $ok

# 3. assumptions are checked in declaration order, no value is kept on failure, errors print one prefix
run h3.use h3.cmd h3.out
ok=1
has h3.out "Error: Assumption \`First' is false: (A > 0)" && has h3.out "Error: Assumption \`Second' is false: (B > A)" \
  && has h3.out "have no values" && has h3.out "-> 3 : Integer" && ! has h3.out "Error: Error:" && ok=0
verdict "false assumptions are refused in order, nothing kept, one Error prefix" $ok

# 4. nothing runs before the values are given, and the state stays empty
run h4.use h4.cmd h4.out
ok=1
n=$(grep -c "^Error: The model constants N have no values. Give them first with the command \`constants'.$" "$T/h4.out")
[ "$n" = "2" ] && ! has h4.out "-> 2 : Integer" && has h4.out "-> 0 : Integer" && ! has h4.out "Error: Error:" && ok=0
verdict "commands are blocked until the constants have values" $ok

# 5. info model prints the constants and the printed model behaves the same
run h1.use info.cmd h5a.out
sed -n '/^model /,/^[0-9]* objects total/p' "$T/h5a.out" | grep -v "objects total" > "$T/h1print.use"
cp "$HERE/h1.cmd" "$T/h1print.cmd"
java -jar "$JAR" -H=$H -nogui -nr -t "$T/h1print.use" "$T/h1print.cmd" < /dev/null 2>&1 | grep -v "^Picked up" | sed 's/^[^ ]*cmd> //' > "$T/h5b.out"
sed 's/^[^ ]*cmd> //' "$T/h1.out" | grep -v "^exit=" > "$T/h5c.out"
ok=1
has h5a.out "constants" && has h5a.out "  S : String" && has h5a.out "assume NonEmpty :" && has h5a.out "(S.size() > 0)" \
  && [ -s "$T/h5b.out" ] && diff -q "$T/h5b.out" "$T/h5c.out" > /dev/null && ok=0
verdict "info model prints constants and the printed model behaves the same" $ok

# 6. model errors at load: exit 1 with a message
run h6.use one.cmd h6.out
ok=1
has h6.out "Constant \`R' has type \`Real'" && has h6.out "exit=1" && ok=0
verdict "constant of type Real is refused at load, exit 1" $ok

# 6b. a constant assigned in an operation body is refused at load, exit 1
run h6b.use one.cmd h6b.out
ok=1
hasi h6b.out "constant" && has h6b.out "N" && has h6b.out "exit=1" && ! has h6b.out "-> 1 : Integer" && ok=0
verdict "assignment to a constant in a body is refused at load, exit 1" $ok

# 7. control: a model without constants runs as before, nothing blocked
run h7.use h7.cmd h7.out
ok=1
has h7.out "-> 2 : Integer" && has h7.out "-> 42 : Integer" && has h7.out "C::small': OK" \
  && ! has h7.out "no values" && ! has h7.out "Error" && ok=0
verdict "model without constants runs unchanged (control)" $ok

[ $FAILED -eq 0 ] && echo "ALL PASS" || echo "SOME FAIL"
rm -rf "$T"
exit $FAILED
