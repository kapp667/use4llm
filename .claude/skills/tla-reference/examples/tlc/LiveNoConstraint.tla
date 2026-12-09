---- MODULE LiveNoConstraint ----
\* LiveConstraint with a finite state space instead of a constraint: TLC finds the violation.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = (x + 2) % 6
Spec == Init /\ [][Next]_x /\ WF_x(Next)
Reach5 == <>(x = 5)
====
