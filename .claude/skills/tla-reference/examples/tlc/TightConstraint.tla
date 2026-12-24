---- MODULE TightConstraint ----
\* The invariant fails at x = 5, past the constraint, so TLC never sees the failure.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = x + 1
Inv == x # 5
Small == x < 3
====
