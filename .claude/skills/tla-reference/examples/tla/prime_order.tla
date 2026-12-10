---- MODULE prime_order ----
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' > 0 /\ x' = (x + 1) % 3
====
