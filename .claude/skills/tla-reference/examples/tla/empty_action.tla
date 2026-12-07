---- MODULE empty_action ----
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 2 /\ x' \in {e \in 0..5 : e > 9}
====
