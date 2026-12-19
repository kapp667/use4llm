---- MODULE LockedRight ----
\* Right map: the lock is hidden (abstract free is TRUE), n is n.
EXTENDS Locked
Abs == INSTANCE LockedAtomic WITH Procs <- {"p1", "p2"}, n <- n, free <- TRUE
Refines == Abs!Spec
====
