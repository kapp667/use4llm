#!/bin/bash
# gen-pairs.sh <shell-testfiles-dir>: writes t254..t257 from claims/out-try-NN.txt, never typed by hand.
E=$(cd "$(dirname "$0")" && pwd); D=$1
emit() { # emit <tNNN> <model> <claim numbers...>
  t=$1; m=$2; shift 2; cp "$E/$m" "$D/$t.use"; : > "$D/$t.in"
  for n in "$@"; do
    f=$E/claims/out-try-$n.txt
    head -1 "$f" | sed 's/^claims\.cmd> //' >> "$D/$t.in"
    tail -n +2 "$f" | sed 's/^/*/' >> "$D/$t.in"
  done; echo exit >> "$D/$t.in"
}
emit t254 funset.use 01 02 03 04 05 06 07
emit t255 funset.use 18 19 20 21 22 23 24
emit t256 empty.use 08 09 10 11 12 13 14
emit t257 empty.use 15 16 17
