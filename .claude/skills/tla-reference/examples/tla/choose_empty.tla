---- MODULE choose_empty ----
EXTENDS Naturals
VARIABLE x
Init == x = CHOOSE e \in 1..3 : e > 5
Next == UNCHANGED x
====
