---- MODULE await_needs_no_label ----
EXTENDS Integers
\* An await needs no label before it. x := 1, the await and y := x are one step, so no state has
\* x = 1 and y = 0. The translator accepts the algorithm, and Same holds in every state.
(* --algorithm await_needs_no_label {
  variables x = 0, y = 0;
  { A: x := 1; await TRUE; y := x; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Same == x = y
====
