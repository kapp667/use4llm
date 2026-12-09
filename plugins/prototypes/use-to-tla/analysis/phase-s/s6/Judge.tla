---- MODULE Judge ----
\* Hand-written judge: a clock variable, a tick step and a deadline invariant, the way a
\* TLA+ author writes RTnow and RTBound without the RealTime module. Bound is 3 here and 2
\* in the broken variant that run-s6.sh builds.
EXTENDS Integers
VARIABLE now
Init == now = 0
Tick == now < 3 /\ now' = now + 1
Next == Tick \/ (now = 3 /\ UNCHANGED now)
Spec == Init /\ [][Next]_now
Deadline == now <= 3
====
