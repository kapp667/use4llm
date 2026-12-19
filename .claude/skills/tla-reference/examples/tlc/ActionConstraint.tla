---- MODULE ActionConstraint ----
\* Only a reset step reaches y = 1. The action constraint forbids reset steps, so TLC never
\* reaches y = 1, then y = 2, and the violation of Inv at y = 2 goes unseen.
EXTENDS Naturals
VARIABLES x, y
Init == x = 0 /\ y = 0
Next == \/ x < 2 /\ x' = x + 1 /\ y' = y
        \/ x = 2 /\ y < 2 /\ x' = 0 /\ y' = y + 1
Inv == y < 2
NoReset == x' >= x
====
