#!/bin/bash
# enum.sh <jar> : runs every schedule of the Choice toy (free = {1,2} and {1}),
# prints each state reached as "x held pc(w1) pc(w2)", then the distinct states per config.
J=$1; cd "$(dirname "$0")"; W=$SCRATCH/u4a/work
st() { printf '?Tuple{x = p.x, held = p.held}\nstep\n'; }
run() { # $1 free-set  rest: step commands
  free=$1; shift; { sed "s/Set{1, 2}/$free/" setup.inc; st; for s in "$@"; do echo "$s"; st; done; } > $W/e.cmd
  java -jar $J -H=$USE_RELEASE -nogui -nr choice.use $W/e.cmd </dev/null 2>/dev/null | python3 -c '
import sys,re
t=sys.stdin.read(); out=[]
for blk in re.findall(r"-> Tuple\{x=(-?\d+),held=Set\{([^}]*)\}\}.*?\n\S*> step\n((?:Process.*\n)+)", t):
  pcs=re.findall(r"Process (w\d) (?:is (done)|at label (\w+))", blk[2])
  print(blk[0], "{"+blk[1]+"}", " ".join(p[0]+"="+(p[1] or p[2]) for p in pcs))'
}
source $SCRATCH/s3env.sh
for free in 'Set{1, 2}' 'Set{1}'; do
  echo "== free = $free"
  { for a in w1 w2; do b=$([ $a = w1 ] && echo w2 || echo w1)
      for c1 in 1 2; do for e2 in 1 2; do run "$free" "step $a 2 $c1" "step $b $e2 1"; done; done
      run "$free" "step $a 1 1"; done; } | sort -u | tee $W/states.txt
  echo "distinct: $(wc -l < $W/states.txt)"
done
