#!/bin/bash
# Derives FunSetBroken.tla from FunSet.tla: the enumeration misses one function.
cd "$(dirname "$0")"
sed -e 's/MODULE FunSet /MODULE FunSetBroken /' \
    -e 's/^Funs == \[S -> T\]$/Funs == [S -> T] \\ {(1 :> "b" @@ 2 :> "b")}/' FunSet.tla > FunSetBroken.tla
cp FunSet.cfg FunSetBroken.cfg
