#!/bin/bash
# split.sh: cuts claims/out-try-all.txt into claims/out-try-NN.txt, one file per command of claims.cmd.
cd "$(dirname "$0")"
awk '/^claims\.cmd> /{ if ($0 == "claims.cmd> ") exit; n++; f=sprintf("claims/out-try-%02d.txt", n) } n>0 { print > f }' claims/out-try-all.txt
