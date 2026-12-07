#!/bin/bash
# mk.sh: writes the PlusCal probes of U9a and runs them with run-probes.sh.
cd "$(dirname "$0")"
cat > Race.tla <<'EOF'
---- MODULE Race ----
EXTENDS Integers
(* --algorithm Race
variables n = 0;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Read: t := n;
  Write: n := t + 1;
end process;
end algorithm; *)
====
EOF
cat > Locked.tla <<'EOF'
---- MODULE Locked ----
EXTENDS Integers
(* --algorithm Locked
variables n = 0, free = TRUE;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Acq: await free; free := FALSE;
  Read: t := n;
  Write: n := t + 1;
  Rel: free := TRUE;
end process;
end algorithm; *)
====
EOF
cat > Stuck.tla <<'EOF'
---- MODULE Stuck ----
EXTENDS Integers
(* --algorithm Stuck
variables free = TRUE;
process Inc \in {"p1", "p2"}
begin
  Acq: await free; free := FALSE;
end process;
end algorithm; *)
====
EOF
cat > Loop.tla <<'EOF'
---- MODULE Loop ----
EXTENDS Integers
(* --algorithm Loop
variables n = 0;
fair process Inc \in {"p1", "p2"}
variables k = 0;
begin
  Start: k := 0;
  Turn: while k < 2 do
    k := k + 1;
    n := n + 1;
  end while;
end process;
end algorithm; *)
AllDone == <>(\A p \in {"p1", "p2"} : pc[p] = "Done")
====
EOF
sed 's/MODULE Loop/MODULE LoopUnfair/; s/algorithm Loop/algorithm LoopUnfair/; s/^fair process/process/' Loop.tla > LoopUnfair.tla
for m in Race Locked Stuck; do printf 'SPECIFICATION Spec\n' > $m.cfg; done
for m in Loop LoopUnfair; do printf 'SPECIFICATION Spec\nPROPERTY AllDone\n' > $m.cfg; done
cp $PLUGINS/prototypes/use-to-tla/units/u8-await/evidence/probes/states.py .
cat > run-probes.sh <<'EOF'
#!/bin/bash
# run-probes.sh: translates each probe with pcal.trans, runs TLC with -dump, writes <M>-states.txt and <M>-tlc.txt.
. $SCRATCH/s3env.sh
cd "$(dirname "$0")"
for m in Race Locked Stuck Loop LoopUnfair; do
  java -cp "$TLA2TOOLS" pcal.trans -nocfg $m.tla > /dev/null 2>&1 || { echo "pcal.trans failed on $m"; continue; }
  java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -metadir /tmp/tlc-u9a-$m -dump $m.dump -config $m.cfg $m.tla 2>&1 | grep -v '^Picked up' > $m-tlc.txt
  python3 states.py $m.dump > $m-states.txt
  rm -rf /tmp/tlc-u9a-$m $m.old
  echo "$m: $(wc -l < $m-states.txt) states; $(grep -E 'Error|violated|Deadlock|No error' $m-tlc.txt | head -2 | tr '\n' ' ')"
done
EOF
bash run-probes.sh
