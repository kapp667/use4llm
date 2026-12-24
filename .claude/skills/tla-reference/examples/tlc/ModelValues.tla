---- MODULE ModelValues ----
\* A model value equals only itself, and TLC compares it with any value without error.
EXTENDS Naturals
CONSTANTS a, b
VARIABLE x
Init == x = 0
Next == UNCHANGED x
Inv == a # x /\ a # b /\ a # "a" /\ a # {} /\ a = a
====
