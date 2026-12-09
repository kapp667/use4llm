#!/bin/bash
# Runs TLC on FunSet and FunSetBroken; writes <name>.out and prints each exit code.
cd "$(dirname "$0")"; source $SCRATCH/s3env.sh
bash mkbroken.sh
for m in FunSet FunSetBroken; do
  d=$(mktemp -d); java -XX:+UseParallelGC -cp $TLA2TOOLS tlc2.TLC -workers 1 -metadir $d $m > $m.out 2>&1; echo "$m exit=$?"; rm -rf $d
done
