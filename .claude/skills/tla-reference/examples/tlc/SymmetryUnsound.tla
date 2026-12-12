---- MODULE SymmetryUnsound ----
\* The invariant names one element of Procs, so the spec is not symmetric in Procs. With
\* SYMMETRY, TLC keeps one state per permutation class and misses owner = p2.
EXTENDS TLC
CONSTANTS Procs, p1, p2
VARIABLE owner
Init == owner \in Procs
Next == UNCHANGED owner
Inv == owner # p2
Perms == Permutations(Procs)
====
