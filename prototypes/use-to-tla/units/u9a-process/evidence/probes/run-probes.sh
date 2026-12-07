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
