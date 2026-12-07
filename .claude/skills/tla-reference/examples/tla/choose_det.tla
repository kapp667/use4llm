---- MODULE choose_det ----
EXTENDS Naturals
VARIABLE x
Init == x = CHOOSE e \in 1..3 : TRUE
Next == x' = CHOOSE e \in 1..3 : e /= x
====
