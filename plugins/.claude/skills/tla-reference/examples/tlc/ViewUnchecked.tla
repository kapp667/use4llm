---- MODULE ViewUnchecked ----
\* The state x = 0, y = 1 breaks the invariant, but its view equals the view of the initial
\* state, so TLC does not check the invariant in it.
EXTENDS Naturals
VARIABLES x, y
Init == x = 0 /\ y = 0
Next == \/ x = 0 /\ x' = 1 /\ y' = y
        \/ x = 1 /\ x' = 0 /\ y' = y + 1
Inv == y < 1
View == x
====
