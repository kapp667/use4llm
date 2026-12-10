---- MODULE SymmetryOff ----
\* SymmetryUnsound without SYMMETRY: TLC finds owner = p2.
EXTENDS TLC
CONSTANTS Procs, p1, p2
VARIABLE owner
Init == owner \in Procs
Next == UNCHANGED owner
Inv == owner # p2
====
