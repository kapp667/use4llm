---- MODULE always_state ----
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x < 3 /\ x' = x + 1
Spec == Init /\ [][Next]_x
ZeroNow == x = 0
ZeroAlways == [](x = 0)
====
