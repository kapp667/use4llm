#!/bin/bash
# Runs today's and the tried USE on the claims; call it under forklock.
S=$SCRATCH; cd $S/u5/evidence
bash run.sh $S/use-u5 empty.use today.cmd claims/out-today-literal.txt
bash run.sh $S/use-u5 map.use claims.cmd claims/out-today-attr.txt
bash run.sh $S/u5/try map.use claims.cmd claims/out-try-all.txt
