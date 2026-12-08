---- MODULE Counter ----
\* Phase E, unit E1: the hand-written judge of counter.use. One counter is created, then
\* incremented while n < 2. Written from the model's meaning, not from the generated spec.
EXTENDS Naturals
VARIABLES born, n
vars == <<born, n>>

Init == born = FALSE /\ n = 0
New == ~born /\ born' = TRUE /\ n' = 0
Inc == born /\ n < 2 /\ n' = n + 1 /\ UNCHANGED born
Next == New \/ Inc

Spec == Init /\ [][Next]_vars
FairSpec == Spec /\ WF_vars(Inc)

\* The counter, once it exists, eventually reaches 2.
Eventually == [](born => <>(n = 2))
\* Once it is 0, it later reaches 2.
LeadsTo == (born /\ n = 0) ~> (born /\ n = 2)
\* Control: it never reaches 3, fairness or not.
Control == [](born => <>(born /\ n = 3))
====
