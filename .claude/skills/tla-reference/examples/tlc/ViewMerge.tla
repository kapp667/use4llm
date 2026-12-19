---- MODULE ViewMerge ----
\* VIEW x makes TLC treat states with the same x as one state. The state x = 0, y = 1 has the
\* view of the initial state, so TLC never explores it and misses y = 2.
EXTENDS Naturals
VARIABLES x, y
Init == x = 0 /\ y = 0
Next == \/ x = 0 /\ x' = 1 /\ y' = y
        \/ x = 1 /\ x' = 0 /\ y' = y + 1
Inv == y < 2
View == x
====
