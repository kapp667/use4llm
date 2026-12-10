---- MODULE LockedWrong ----
\* Wrong map: the identity, so the step Acq (free := FALSE) is neither a stutter nor a Run.
EXTENDS Locked
Abs == INSTANCE LockedAtomic WITH Procs <- {"p1", "p2"}, n <- n, free <- free
Refines == Abs!Spec
====
