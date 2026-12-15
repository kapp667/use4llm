---- MODULE LockedSelf ----
\* Map of #208: free is read through self as n < 1, so the abstract lock is closed once n reaches 1.
EXTENDS Locked
Abs == INSTANCE LockedAtomic WITH Procs <- {"p1", "p2"}, n <- n, free <- (n < 1)
Refines == Abs!Spec
====
