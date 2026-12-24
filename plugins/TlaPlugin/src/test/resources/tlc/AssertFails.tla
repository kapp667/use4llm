---- MODULE AssertFails ----
EXTENDS Integers, TLC
VARIABLE x
Init == x = 0
Next == Assert(x # 0, "Counter::probe: assertion 'x is not zero' failed") /\ x' = x
====
