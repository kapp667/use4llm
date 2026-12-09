#!/bin/bash
# Usage: bash run.sh <worktree>
# Builds USE from the worktree (offline, no tests), then runs end-to-end cases
# through the jar and prints PASS <case> / FAIL <case>, then ALL PASS or SOME FAIL.
W="$1"
[ -d "$W" ] || { echo "usage: bash run.sh <worktree>"; exit 2; }
H=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT

(cd "$W" && mvn -q -B -o -pl use-core,use-gui -am package -DskipTests) > "$T/build.log" 2>&1 \
  || { echo "BUILD FAILED"; tail -20 "$T/build.log"; echo "SOME FAIL"; exit 1; }

# run <model> <script>: output into $T/out, exit code into $T/code
run() {
  java -jar "$W/use-gui/target/use-gui.jar" -H="$H" -nogui -nr "$1" "$2" 2>&1 \
    | grep -v "_JAVA_OPTIONS\|JAVA_TOOL_OPTIONS" > "$T/out"
  echo "${PIPESTATUS[0]}" > "$T/code"
}
code() { cat "$T/code"; }
has() { grep -qF -- "$1" "$T/out"; }
ALL=1
verdict() { # name, 0=pass
  if [ "$2" = 0 ]; then echo "PASS $1"; else echo "FAIL $1"; ALL=0; fi
}

# ---------------------------------------------------------------- models
cat > "$T/sum-plain.use" <<'EOF'
model SumPlain

class Acc
attributes
  total : Integer
operations
  sumTo(n : Integer) : Integer
  begin
    declare i : Integer;
    i := 1;
    self.total := 0;
    while i <= n do
      if i.mod(2) = 0 then
        self.total := self.total + i
      else
        self.total := self.total + i * 10
      end;
      i := i + 1
    end;
    result := self.total
  end
  post sumOk: result = self.total
end
EOF

cat > "$T/sum-labelled.use" <<'EOF'
model SumLabelled

class Acc
attributes
  total : Integer
operations
  sumTo(n : Integer) : Integer
  begin
    declare i : Integer;
    label start:
    i := 1;
    self.total := 0;
    label top:
    while i <= n do
      if i.mod(2) = 0 then
        label even:
        self.total := self.total + i
      else
        label odd:
        self.total := self.total + i * 10
      end;
      label step:
      i := i + 1
    end;
    label done:
    result := self.total
  end
  post sumOk: result = self.total
end
EOF

cat > "$T/sum.cmd" <<'EOF'
!a := new Acc
!x := a.sumTo(5)
?x
?a.total
EOF

cat > "$T/sum-badpost.use" <<'EOF'
model SumBadPost

class Acc
attributes
  total : Integer
operations
  sumTo(n : Integer) : Integer
  begin
    label start:
    self.total := n;
    label done:
    result := self.total
  end
  post wrong: result = n + 1
end
EOF

cat > "$T/nested.use" <<'EOF'
model Nested

class A
attributes
  n : Integer
operations
  go()
  begin
    label first:
    label second:
    self.n := 1
  end
end
EOF

cat > "$T/dup-deep.use" <<'EOF'
model DupDeep

class A
attributes
  n : Integer
operations
  go(k : Integer)
  begin
    declare i : Integer;
    i := 0;
    if k > 0 then
      while i < k do
        label p:
        i := i + 1
      end
    else
      label q:
      self.n := 0
    end;
    label p:
    self.n := i
  end
end
EOF

cat > "$T/same-name-ok.use" <<'EOF'
model SameNameOk

class A
attributes
  n : Integer
operations
  go()
  begin
    label p:
    self.n := 1
  end
  stop()
  begin
    label p:
    self.n := 2
  end
end

class B
attributes
  n : Integer
operations
  go()
  begin
    label p:
    self.n := 3
  end
end
EOF
cat > "$T/same-name-ok.cmd" <<'EOF'
!a := new A
!b := new B
!a.go()
!b.go()
?a.n + b.n
!a.stop()
?a.n + b.n
EOF

cat > "$T/ident.use" <<'EOF'
model Ident

class Box
attributes
  label : Integer
operations
  put(label : Integer)
  begin
    declare label2 : Integer;
    label2 := label;
    self.label := label2 + 1
  end
  twice()
  begin
    declare label : Integer;
    label := self.label;
    label := label * 2;
    self.label := label
  end
end
EOF
cat > "$T/ident.cmd" <<'EOF'
!b := new Box
!b.put(4)
?b.label
!b.twice()
?b.label
EOF

cat > "$T/shell.use" <<'EOF'
model Shell

class Cell
attributes
  v : Integer
end
EOF
cat > "$T/shell.cmd" <<'EOF'
!c := new Cell
!c.v := 1
!label step: c.v := c.v + 1
!label step: c.v := c.v + 10
?c.v
!label := 3
?label
EOF

# ---------------------------------------------------------------- cases
# 1. control, passes today: the unlabelled body gives the expected values
run "$T/sum-plain.use" "$T/sum.cmd"
{ has "-> 96 : Integer" && [ "$(grep -c -- '-> 96 : Integer' "$T/out")" = 2 ] && [ "$(code)" = 0 ]; }
verdict "control-plain-body-runs" $?

# 2. labelled body: same values as the unlabelled body, postcondition holds
run "$T/sum-labelled.use" "$T/sum.cmd"
{ [ "$(grep -c -- '-> 96 : Integer' "$T/out")" = 2 ] && [ "$(code)" = 0 ] && ! has "does not hold" && ! has "Error"; }
verdict "labelled-body-same-state-and-value" $?

# 3. a false postcondition is still reported on a labelled operation
run "$T/sum-badpost.use" "$T/sum.cmd"
{ has "does not hold" || has "postcondition false"; }
verdict "labelled-body-false-postcondition-still-reported" $?

# 4. two labels on one statement: load error, exit 1
run "$T/nested.use" "$T/sum.cmd"
{ [ "$(code)" = 1 ] && has "Could not compile soil defined operation" && has "cannot carry a second label" && has "\`second'"; }
verdict "nested-label-refused" $?

# 5. a name used twice in one body, in nested positions: load error, exit 1
run "$T/dup-deep.use" "$T/sum.cmd"
{ [ "$(code)" = 1 ] && has "Could not compile soil defined operation" && has "is used twice" && has "\`p'"; }
verdict "duplicate-name-refused" $?

# 6. same name in two operations and two classes loads and runs
run "$T/same-name-ok.use" "$T/same-name-ok.cmd"
{ has "-> 4 : Integer" && has "-> 5 : Integer" && [ "$(code)" = 0 ]; }
verdict "same-name-in-other-scopes-loads" $?

# 7. control, passes today: label stays a name (parameter, local, attribute)
run "$T/ident.use" "$T/ident.cmd"
{ has "-> 5 : Integer" && has "-> 10 : Integer" && [ "$(code)" = 0 ]; }
verdict "control-label-stays-an-identifier" $?

# 8. shell statement with a label: runs, and a repeated name is fine in the shell
run "$T/shell.use" "$T/shell.cmd"
{ has "-> 12 : Integer" && has "-> 3 : Integer" && [ "$(code)" = 0 ]; }
verdict "shell-label-statement" $?

# 9. printing: each label on its own line
cat > "$T/info.cmd" <<'EOF'
info model
EOF
run "$T/sum-labelled.use" "$T/info.cmd"
{ grep -qE '^ +label even:$' "$T/out" && grep -qE '^ +label done:$' "$T/out"; }
verdict "info-model-prints-labels" $?

if [ "$ALL" = 1 ]; then echo "ALL PASS"; else echo "SOME FAIL"; exit 1; fi
