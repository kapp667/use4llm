---- MODULE RaceRefines ----
\* The identity map: the lost update (p2 writes n = 1 over n = 1, last := p2) is no Run and no stutter.
EXTENDS RaceLast
Abs == INSTANCE RaceAtomic WITH Procs <- {"p1", "p2"}, n <- n, last <- last
Refines == Abs!Spec
====
