---- MODULE init_eq_vs_in ----
EXTENDS Integers
\* x = S gives x the set S itself; y \in S gives one initial state per element.
(* --algorithm init_eq_vs_in {
  variables x = 1..3, y \in 1..3;
  { a: skip }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Inv == x = {1, 2, 3} /\ y \in 1..3
====
