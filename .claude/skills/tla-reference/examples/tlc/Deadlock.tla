---- MODULE Deadlock ----
\* Next is disabled at x = 2: TLC reports a deadlock by default.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 2 /\ x' = x + 1
Spec == Init /\ [][Next]_x
====
