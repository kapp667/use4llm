---- MODULE eventually_always ----
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = 1 - x
Spec == Init /\ [][Next]_x /\ WF_x(Next)
OftenZero == []<>(x = 0)
StaysZero == <>[](x = 0)
====
