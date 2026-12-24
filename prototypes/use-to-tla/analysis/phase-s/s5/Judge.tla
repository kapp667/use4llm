---- MODULE Judge ----
\* Hand-written judge of unit S5 for s5.use: the counters n and k of one object, each stopping at 2.
\* The cfg files JudgeView, JudgeAC, JudgeDL, JudgeAngle and JudgeBase each give TLC one of the keys.
EXTENDS Naturals
VARIABLES n, k
vars == <<n, k>>

Init == n = 0 /\ k = 0
inc == n < 2 /\ n' = n + 1 /\ k' = k
tick == k < 2 /\ k' = k + 1 /\ n' = n
Next == inc \/ tick
Spec == Init /\ [][Next]_vars /\ WF_vars(tick)

ViewN == <<n>>
ViewNK == <<n, k>>
AC == k' <= 1
PropTick == []<><<tick>>_vars
====
