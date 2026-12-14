#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests) and runs end-to-end U9b journeys.
. $SCRATCH/s3env.sh
wt=$(cd "$1" && pwd)
if [ -z "$SKIPBUILD" ]; then
  (cd "$wt" && bazel build //use-assembly:use_home >/tmp/u9b-hidden-build.log 2>&1) || echo "BUILD FAILED (see /tmp/u9b-hidden-build.log)"
fi
jar=$wt/bazel-bin/use-assembly/use_home/lib/use-gui.jar
T=$(mktemp -d); cd $T
fail=0
# runcase <model> <cmd> <name>: runs <model>.use with <cmd>.cmd and checks <name>.exp (ordered regexes, one per line)
runcase() {
  m=$1; c=$2; n=$3
  java -jar "$jar" -H="$USE_RELEASE" -nogui -nr $m.use $c.cmd </dev/null 2>&1 | grep -v '^Picked up' | sed -e 's/^[A-Za-z0-9_.]*> //' > $c.out
  if python3 -I - $c.out $n.exp <<'PY'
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

cat > proc.use <<'EOF'
model Proc
class Lock
attributes
  free : Boolean
  n : Integer
operations
  acquire()
  begin
    label Acq: await self.free;
    self.free := false
  end
  add(k : Integer)
  begin
    declare t : Integer;
    label Read: t := self.n;
    label Write: self.n := t + k
  end
  release()
  begin
    label Rel: self.free := true
  end
  plain()
  begin
    self.n := self.n + 10
  end
end
class Inc
attributes
  l : Lock
operations
  process run()
  begin
    label Start: self.l.acquire();
    label Crit: self.l.add(1);
    label Leave: self.l.release()
  end
end
class Racer
attributes
  l : Lock
operations
  process run()
  begin
    label Start: self.l.add(1)
  end
end
class Plain
attributes
  l : Lock
operations
  process run()
  begin
    label Start: self.l.plain();
    label Fin: self.l.n := self.l.n
  end
end
class Looper
attributes
  l : Lock
operations
  process run()
  begin
    declare k : Integer;
    label S: k := 0;
    label T: while k < 2 do
      k := k + 1;
      self.l.add(1)
    end
  end
end
EOF

# control: passes before and after. A callee with no label runs inside the step, and a labelled operation
# called outside a process runs to its end.
cat > control.cmd <<'EOF'
!create l : Lock
!l.free := true
!l.n := 0
!create q : Plain
!q.l := l
step q
?l.n
!l.add(1)
?l.n
step q
step
EOF
printf '%s\n' '^Process q at label Fin\.$' '^-> 10 : Integer' '^-> 11 : Integer' '^Process q is done\.$' '^Process q is done\.$' > control.exp
runcase proc control control

# case 1: the lost update, the other way round (r2 first), then the same two processes run one after the other
cat > mirror.cmd <<'EOF'
!create l : Lock
!l.free := true
!l.n := 0
!create r1, r2 : Racer
!r1.l := l
!r2.l := l
step r2
step r1
step r2
step r1
?l.n
step r2
step r1
?l.n
step
EOF
printf '%s\n' '^Process r2 at label Read in Lock::add\.$' '^Process r1 at label Read in Lock::add\.$' '^Process r2 at label Write in Lock::add\.$' '^Process r1 at label Write in Lock::add\.$' '^-> 0 : Integer' '^Process r2 is done\.$' '^Process r1 is done\.$' '^-> 1 : Integer' '^Process r1 is done\.$' '^Process r2 is done\.$' > mirror.exp
runcase proc mirror mirror

cat > serial.cmd <<'EOF'
!create l : Lock
!l.free := true
!l.n := 0
!create r1, r2 : Racer
!r1.l := l
!r2.l := l
step r1
step r1
step r1
step r2
step r2
step r2
?l.n
EOF
printf '%s\n' '^Process r1 at label Read in Lock::add\.$' '^Process r1 at label Write in Lock::add\.$' '^Process r1 is done\.$' '^Process r2 at label Read in Lock::add\.$' '^Process r2 at label Write in Lock::add\.$' '^Process r2 is done\.$' '^-> 2 : Integer' > serial.exp
runcase proc serial serial

# case 2: a procedure called at the end of each turn of a labelled while; the caller runs on to the loop label
cat > loop.cmd <<'EOF'
!create l : Lock
!l.free := true
!l.n := 0
!create k : Looper
!k.l := l
step k
step k
step k
step k
?l.n
step k
step k
step k
?l.n
step k
step
EOF
printf '%s\n' '^Process k at label T\.$' '^Process k at label Read in Lock::add\.$' '^Process k at label Write in Lock::add\.$' '^Process k at label T\.$' '^-> 1 : Integer' '^Process k at label Read in Lock::add\.$' '^Process k at label Write in Lock::add\.$' '^Process k at label T\.$' '^-> 2 : Integer' '^Process k is done\.$' '^Process k is done\.$' > loop.exp
runcase proc loop loop

# case 3: write to a file after steps inside procedures, then replay the file
cat > wr.cmd <<'EOF'
!create l : Lock
!l.free := true
!l.n := 0
!create p1, p2 : Inc
!p1.l := l
!p2.l := l
step p1
step p2
step p1
step p2
step p1
write wr.soil
EOF
printf '%s\n' '^Process p1 at label Acq in Lock::acquire\.$' '^Process p2 at label Acq in Lock::acquire\.$' '^Process p1 at label Crit\.$' '^Process p2 blocked at await self\.free in Lock::acquire\.$' '^Process p1 at label Read in Lock::add\.$' > wr.exp
runcase proc wr wr
cat > wrreplay.cmd <<'EOF'
open wr.soil
step
?Tuple{n = l.n, free = l.free}
step p2
step p1
step p1
step p1
step p1
step p2
step
?l.n
EOF
printf '%s\n' '^Process p1 at label Read in Lock::add\.$' '^Process p2 blocked at await self\.free in Lock::acquire\.$' 'Tuple\{n=0,free=false\}' '^Error: Process p2 is still blocked' '^Process p1 at label Write in Lock::add\.$' '^Process p1 at label Leave\.$' '^Process p1 at label Rel in Lock::release\.$' '^Process p1 is done\.$' '^Process p2 at label Crit\.$' '^Process p1 is done\.$' '^Process p2 at label Crit\.$' '^-> 1 : Integer' > wrreplay.exp
if [ -f wr.soil ]; then runcase proc wrreplay wrreplay; else echo "FAIL wrreplay (no wr.soil)"; fail=1; fi

[ $fail = 0 ] && echo "ALL PASS" || echo "SOME FAIL"
echo "outputs in $T"
