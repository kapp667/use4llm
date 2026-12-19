---- MODULE PrintEval ----
\* Print returns its second argument and prints its first one each time TLC evaluates it.
EXTENDS Naturals, TLC
VARIABLE x
Init == x \in {1, 2} /\ PrintT(<<"init", x>>)
Next == UNCHANGED x
====
