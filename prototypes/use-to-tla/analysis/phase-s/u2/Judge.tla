---- MODULE Judge ----
\* Hand-written judge for run-u2.sh: the counter of probes/constants.use as TLA+ with constants.
EXTENDS Integers

CONSTANTS N, K
ASSUME Positive == N > 0
ASSUME InRange == \A k \in K : k <= N

VARIABLE n

Init == n = 0
Next == n < N /\ n' = n + 1
Spec == Init /\ [][Next]_n

Listed == n = 0 \/ n \in K \/ n = N
====
