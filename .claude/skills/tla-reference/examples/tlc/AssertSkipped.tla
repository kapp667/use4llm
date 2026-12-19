---- MODULE AssertSkipped ----
\* TLC evaluates \/ left to right and stops at the first true disjunct, so this Assert never runs.
EXTENDS Naturals, TLC
VARIABLE x
Init == x = 0
Next == x < 3 /\ x' = x + 1
Inv == x < 10 \/ Assert(FALSE, "never evaluated")
====
