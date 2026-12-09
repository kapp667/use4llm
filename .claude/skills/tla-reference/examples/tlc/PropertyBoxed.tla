---- MODULE PropertyBoxed ----
\* The same predicate as []P under PROPERTY fails at x = 3.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 5 /\ x' = x + 1
Spec == Init /\ [][Next]_x
Below3 == x < 3
AlwaysBelow3 == []Below3
====
