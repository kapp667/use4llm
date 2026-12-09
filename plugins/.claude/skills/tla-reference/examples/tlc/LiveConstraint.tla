---- MODULE LiveConstraint ----
\* x takes only even values, so <>(x = 5) is false. The constraint cuts the graph at x = 4,
\* the only behaviors left are not fair, and TLC reports no error.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = x + 2
Spec == Init /\ [][Next]_x /\ WF_x(Next)
Reach5 == <>(x = 5)
Small == x < 4
====
