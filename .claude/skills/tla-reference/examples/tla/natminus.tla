---- MODULE natminus ----
EXTENDS Naturals, TLC
VARIABLE v
ASSUME PrintT(<<"natminus", 2 - 3>>)
ASSUME PrintT(<<"natminus-in-Nat", (2 - 3) \in Nat>>)
Init == v = 0
Next == UNCHANGED v
====
