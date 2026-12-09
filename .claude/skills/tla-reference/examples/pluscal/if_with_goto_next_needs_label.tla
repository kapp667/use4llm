---- MODULE if_with_goto_next_needs_label ----
EXTENDS Integers
(* --algorithm if_with_goto_next_needs_label {
  variables x = 0;
  { A: if (x = 0) { goto C }; x := 2; C: skip; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
