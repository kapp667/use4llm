---- MODULE Counts ----
\* 3 initial states, each with 2 successors, and every state may stutter.
\* TLC counts 3 + 3 * 2 + 6 = 15 generated states and 3 + 6 = 9 distinct ones.
EXTENDS Naturals
VARIABLES x, y
Init == x \in 0..2 /\ y = 0
Next == \/ y = 0 /\ y' \in {1, 2} /\ x' = x
        \/ y # 0 /\ UNCHANGED <<x, y>>
====
