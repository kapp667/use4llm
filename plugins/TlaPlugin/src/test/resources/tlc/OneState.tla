---- MODULE OneState ----
EXTENDS Integers
VARIABLE x
Init == x = 0
Next == UNCHANGED x
====
