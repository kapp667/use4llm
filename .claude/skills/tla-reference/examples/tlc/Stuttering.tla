---- MODULE Stuttering ----
\* Without fairness a behavior may stop at x = 0 forever. TLC ends the trace with "Stuttering".
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 3 /\ x' = x + 1
Spec == Init /\ [][Next]_x
Reach3 == <>(x = 3)
====
