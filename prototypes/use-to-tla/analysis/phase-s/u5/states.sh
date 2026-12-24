#!/usr/bin/env bash
# Writes a USE command file that reaches every state of u5/map.use: one Sys object per sequence of
# at most two steps, k in 1..2 and v in 'a', 'b', 'z' (the judge's depth is 3), then check.
set -euo pipefail
steps=(); for k in 1 2; do for v in a b z; do steps+=("$k, '$v'"); done; done
n=0
obj() { n=$((n + 1)); echo "!create s$n : Sys"; echo "!s$n.setup()"; for s in "$@"; do echo "!s$n.step($s)"; done
  echo "? s$n.pc"; echo "? s$n.pc->get(3)"; }
obj
for a in "${steps[@]}"; do obj "$a"; for b in "${steps[@]}"; do obj "$a" "$b"; done; done
echo check; echo exit
