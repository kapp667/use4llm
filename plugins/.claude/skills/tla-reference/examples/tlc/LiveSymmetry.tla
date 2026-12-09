---- MODULE LiveSymmetry ----
\* TLC warns when SYMMETRY and a liveness property are checked together.
EXTENDS TLC
CONSTANTS Procs
VARIABLE owner
Init == owner \in Procs
Next == owner' \in Procs
Spec == Init /\ [][Next]_owner
Live == <>(owner \in Procs)
Perms == Permutations(Procs)
====
