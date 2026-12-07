---- MODULE macro_while_accepted ----
EXTENDS Integers
\* The manual forbids while in a macro. The jar accepts it when the call is the first statement of
\* a labelled step: that label becomes the loop's label. Anywhere else it reports a missing label.
(* --algorithm macro_while_accepted {
  variables x = 0, y = 0;
  macro Loop() { while (x < 2) { x := x + 1 } }
  { A: Loop(); B: y := x; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == pc = "Done" => y = 2
====
