---- MODULE LockedAtomic ----
\* The atomic reading of locked.use: the body of run() is one step of any process, as `!p.run()`
\* runs it in USE. Process locals (t) and the program counter are not variables of this reading.
EXTENDS Integers
CONSTANT Procs
VARIABLES n, free
vars == << n, free >>
Init == n = 0 /\ free = TRUE
\* Acq: await free; free := FALSE; Read: t := n; Write: n := t + 1; Rel: free := TRUE
Run(p) == free /\ n' = n + 1 /\ free' = TRUE
Next == \E p \in Procs : Run(p)
Spec == Init /\ [][Next]_vars
====
