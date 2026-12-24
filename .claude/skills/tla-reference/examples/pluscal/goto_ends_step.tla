---- MODULE goto_ends_step ----
EXTENDS Integers
\* goto sets pc and ends the step; the statement after it is skipped.
(* --algorithm goto_ends_step {
  variables x = 0;
  { A: x := 1; goto C; B: x := 99; C: skip; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Inv == x /= 99 /\ pc \in {"A", "B", "C", "Done"}
====
