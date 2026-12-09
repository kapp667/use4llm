---- MODULE ConstraintEdge ----
\* The first state outside the constraint (x = 3) is still checked against the invariant.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = x + 1
Inv == x # 3
Small == x < 3
====
