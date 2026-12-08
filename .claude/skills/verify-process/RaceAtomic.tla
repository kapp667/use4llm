---- MODULE RaceAtomic ----
\* The atomic reading of race.use: Read and Write as one step of any process.
EXTENDS Integers
CONSTANT Procs
VARIABLES n, last
Init == n = 0 /\ last = "none"
Run(p) == n' = n + 1 /\ last' = p
Spec == Init /\ [][\E p \in Procs : Run(p)]_<< n, last >>
====
