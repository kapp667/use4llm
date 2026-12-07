---- MODULE choose_nondet ----
EXTENDS Naturals
VARIABLE x
Init == x \in 1..3
Next == \E e \in 1..3 : e /= x /\ x' = e
====
