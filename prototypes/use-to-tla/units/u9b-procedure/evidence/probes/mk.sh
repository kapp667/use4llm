#!/bin/bash
# mk.sh: writes the U9b PlusCal probes, translates them and runs TLC; states go to <M>.dump.
. "$SCRATCH/s3env.sh"
cd "$(dirname "$0")"
cat > Proc.tla <<'P'
---- MODULE Proc ----
EXTENDS Integers, Sequences
(* --algorithm Proc
variables free = TRUE, n = 0;
procedure acquire()
begin
  Acq: await free;
       free := FALSE;
       return;
end procedure;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
procedure release()
begin
  Rel: free := TRUE;
       return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call acquire();
  Crit: call add(1);
  Leave: call release();
end process;
end algorithm; *)
====
P
cat > ProcRace.tla <<'P'
---- MODULE ProcRace ----
EXTENDS Integers, Sequences
(* --algorithm ProcRace
variables n = 0;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call add(1);
end process;
end algorithm; *)
====
P
for m in Proc ProcRace; do
  java -cp "$TLA2TOOLS" pcal.trans -nocfg $m.tla > $m-pcal.txt 2>&1
  printf 'SPECIFICATION Spec\nCONSTANT defaultInitValue = defaultInitValue\n' > $m.cfg
  java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -deadlock -workers 1 -metadir "$SCRATCH/u9b/work/tlc-$m" -dump $m.dump $m.tla > $m-tlc.txt 2>&1
  rm -rf "$SCRATCH/u9b/work/tlc-$m"
  echo "$m: $(grep -E 'distinct states|rror' $m-tlc.txt | tr '\n' ' ')"
done
