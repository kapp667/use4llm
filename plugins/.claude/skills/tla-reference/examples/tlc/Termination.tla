---- MODULE Termination ----
\* Intended termination is a stuttering step from the final state. Deadlock checking stays on
\* and still catches a stuck state that is not the final one (x = 1 when flag is TRUE).
EXTENDS Naturals
VARIABLES x, flag
vars == <<x, flag>>
Init == x = 0 /\ flag \in BOOLEAN
Step == x < 2 /\ ~(x = 1 /\ flag) /\ x' = x + 1 /\ UNCHANGED flag
Done == x = 2 /\ UNCHANGED vars
Next == Step \/ Done
Spec == Init /\ [][Next]_vars
====
