---- MODULE outside_domain ----
EXTENDS Naturals
VARIABLE x
f == [i \in 1..2 |-> i]
Init == x = f[3]
Next == UNCHANGED x
====
