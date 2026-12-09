---- MODULE subscript_full ----
EXTENDS Naturals
VARIABLES x, y
Init == x = 0 /\ y = 0
Next == x' = x /\ y' = 1 - y
Spec == Init /\ [][Next]_<<x, y>>
OnlyIncX == [][x' = x + 1]_<<x, y>>
====
