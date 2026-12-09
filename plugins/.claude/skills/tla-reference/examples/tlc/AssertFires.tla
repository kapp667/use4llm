---- MODULE AssertFires ----
\* An Assert that TLC evaluates to FALSE stops the run with an error and its message.
EXTENDS Naturals, TLC
VARIABLE x
Init == x = 0
Next == x < 3 /\ x' = x + 1 /\ Assert(x' # 2, "x reached 2")
====
