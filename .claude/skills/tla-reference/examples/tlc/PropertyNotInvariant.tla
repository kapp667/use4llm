---- MODULE PropertyNotInvariant ----
\* A state predicate listed under PROPERTY is a temporal formula true when the first state
\* satisfies it, so TLC checks it on the initial states only.
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 5 /\ x' = x + 1
Spec == Init /\ [][Next]_x
Below3 == x < 3
====
