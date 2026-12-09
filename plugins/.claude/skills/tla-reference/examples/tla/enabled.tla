---- MODULE enabled ----
EXTENDS Naturals
VARIABLE x
Inc == x < 3 /\ x' = x + 1
Reset == x = 3 /\ x' = 0
Init == x = 0
Next == Inc \/ Reset
EnabledMeansGuard == (ENABLED Inc) = (x < 3)
====
