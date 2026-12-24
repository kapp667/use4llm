---- MODULE EmptyInit ----
\* Init picks from an empty set: no initial state, and TLC still says "No error has been found".
EXTENDS Naturals
VARIABLE x
Init == x \in {n \in 1..3 : n > 5}
Next == x' = x + 1
Inv == x < 0   \* false in every state, but there is no state to check
====
