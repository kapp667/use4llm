#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests) and runs end-to-end U9a journeys.
. $SCRATCH/s3env.sh
wt=$(cd "$1" && pwd)
if [ -z "$SKIPBUILD" ]; then
  (cd "$wt" && bazel build //use-assembly:use_home >/tmp/u9a-hidden-build.log 2>&1) || echo "BUILD FAILED (see /tmp/u9a-hidden-build.log)"
fi
jar=$wt/bazel-bin/use-assembly/use_home/lib/use-gui.jar
T=$(mktemp -d); cd $T
fail=0
# runcase <name>: runs <name>.use with <name>.cmd and checks <name>.exp (ordered regexes, one per line)
runcase() {
  n=$1
  java -jar "$jar" -H="$USE_RELEASE" -nogui -nr $n.use $n.cmd </dev/null 2>&1 | grep -v '^Picked up' | sed -e 's/^[A-Za-z0-9_.]*> //' > $n.out
  if python3 -I - $n.out $n.exp <<'PY'
import re,sys
out=[l.rstrip('\n') for l in open(sys.argv[1])]
i=0
for pat in [l.rstrip('\n') for l in open(sys.argv[2]) if l.strip()]:
    while i<len(out) and not re.search(pat,out[i]): i+=1
    if i==len(out): print("  missing (in order): "+pat); sys.exit(1)
    i+=1
PY
  then echo "PASS $n"; else echo "FAIL $n"; fail=1; fi
}

# control: passes before and after. A label in a plain operation does not cut the call; a blocked await resumes (U8).
cat > control.use <<'EOF'
model Control
class Acc
attributes
  x : Integer
operations
  bump()
  begin
    declare t : Integer;
    label R: t := self.x;
    label W: self.x := t + 3
  end
  waitpos()
  begin
    label G: await self.x > 5;
    self.x := self.x + 100
  end
end
EOF
cat > control.cmd <<'EOF'
!create a : Acc
!a.x := 0
!a.bump()
?a.x
!a.waitpos()
!a.bump()
!a.bump()
resume 1
?a.x
EOF
printf '%s\n' '^-> 3 : Integer' 'blocked at await' '^-> 109 : Integer' > control.exp
runcase control

# journey 1: a transfer in two steps; the invariant fails between them and holds after (states are visible mid-process)
cat > transfer.use <<'EOF'
model Transfer
class Acct
attributes
  a : Integer
  b : Integer
  total : Integer
operations
  process transfer()
  begin
    label Debit: self.a := self.a - 1;
    label Credit: self.b := self.b + 1
  end
end
constraints
context Acct inv balanced: self.a + self.b = self.total
EOF
cat > transfer.cmd <<'EOF'
!create t : Acct
!t.a := 5
!t.b := 0
!t.total := 5
check
step t
check
?t.a
step t
check
?Tuple{a = t.a, b = t.b}
step
step t
EOF
printf '%s\n' 'checked 1 invariant in .*, 0 failures' '^Process t at label Credit\.$' 'FAILED' 'checked 1 invariant in .*, 1 failure' '^-> 4 : Integer' '^Process t is done\.$' 'checked 1 invariant in .*, 0 failures' 'Tuple\{a=4,b=1\}' '^Process t is done\.$' '^Error: Process t is done\.$' > transfer.exp
runcase transfer

# journey 2: producer and consumer of different classes; a local kept across steps; await at the start of a step
cat > pc.use <<'EOF'
model Pc
class Buf
attributes
  n : Integer
  got : Integer
end
class Prod
attributes
  buf : Buf
operations
  process run()
  begin
    label P1: self.buf.n := self.buf.n + 1;
    label P2: self.buf.n := self.buf.n + 1
  end
end
class Cons
attributes
  buf : Buf
operations
  process run()
  begin
    declare mine : Integer;
    label W: await self.buf.n > 0;
    mine := self.buf.n;
    self.buf.n := self.buf.n - 1;
    label S: self.buf.got := mine
  end
end
EOF
cat > pc.cmd <<'EOF'
!create b : Buf
!b.n := 0
!b.got := 0
!create p : Prod
!p.buf := b
!create c : Cons
!c.buf := b
step c
step c
step p
step c
?Tuple{n = b.n, got = b.got}
step p
step c
?Tuple{n = b.n, got = b.got}
step
EOF
printf '%s\n' '^Process c blocked at await' '^Error: Process c is still blocked' '^Process p at label P2\.$' '^Process c at label S\.$' 'Tuple\{n=0,got=0\}' '^Process p is done\.$' '^Process c is done\.$' 'Tuple\{n=1,got=1\}' '^Process c is done\.$' > pc.exp
runcase pc

# journey 3: goto in a branch (retry loop), then write to a file and replay it
cat > cas.use <<'EOF'
model Cas
class Cell
attributes
  v : Integer
end
class Inc
attributes
  cell : Cell
operations
  process run()
  begin
    declare seen : Integer;
    label Try: seen := self.cell.v;
    label Cas: if self.cell.v = seen then self.cell.v := seen + 1 else goto Try end
  end
end
EOF
cat > cas.cmd <<'EOF'
!create k : Cell
!k.v := 0
!create p1, p2 : Inc
!p1.cell := k
!p2.cell := k
step p1
step p2
step p1
?k.v
step p2
step p2
step p2
?k.v
write cas.soil
EOF
printf '%s\n' '^Process p1 at label Cas\.$' '^Process p2 at label Cas\.$' '^Process p1 is done\.$' '^-> 1 : Integer' '^Process p2 at label Try\.$' '^Process p2 at label Cas\.$' '^Process p2 is done\.$' '^-> 2 : Integer' > cas.exp
runcase cas
cat > casreplay.cmd <<'EOF'
open cas.soil
?k.v
step
EOF
cp cas.use casreplay.use
printf '%s\n' '^Process p1 at label Cas\.$' '^Process p2 at label Try\.$' '^-> 2 : Integer' '^Process p1 is done\.$' '^Process p2 is done\.$' > casreplay.exp
if [ -f cas.soil ]; then runcase casreplay; else echo "FAIL casreplay (no cas.soil)"; fail=1; fi

# journey 4: refused forms, different from the committed tests
cat > refuse.use <<'EOF'
model Refuse
class Z
operations
  process a()
  begin
    label L: goto L
  end
end
class Y
operations
  b() : Integer = 1
end
EOF
cat > refuse.cmd <<'EOF'
!create z : Z
!create y : Y
step y
!z.a()
step z
step z
step nobody
step
EOF
printf '%s\n' '^Error: Object `y. is not a process: class `Y. has no process operation\.' '^Error: Operation `Z::a. is the body of a process; run its steps with `step z.\.' '^Process z at label L\.$' '^Process z at label L\.$' '^Error: No object `nobody.\.' '^Process z at label L\.$' > refuse.exp
runcase refuse
[ $fail = 0 ] && echo "ALL PASS" || echo "SOME FAIL"
echo "outputs in $T"
