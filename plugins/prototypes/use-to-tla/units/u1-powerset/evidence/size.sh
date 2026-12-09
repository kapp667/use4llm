#!/bin/bash
# usage: size.sh <jar> <n>...  times ?Set{1..n}->powerset()->size() in its own JVM
E=$SCRATCH/u1/evidence
jar=$1; shift
for n in "$@"; do
  echo "?Set{1..$n}->powerset()->size()" > $E/size-$n.cmd
  s=$(date +%s.%N)
  timeout 300 bash $E/run.sh "$jar" $E/powerset.use $E/size-$n.cmd | grep -E '^->|Exception|Error|exit=' | head -5
  e=$(date +%s.%N)
  echo "n=$n seconds=$(echo "$e - $s" | bc)"
  rm -f $E/size-$n.cmd
done
