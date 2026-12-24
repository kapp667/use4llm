---- MODULE macro_inlined_in_step ----
EXTENDS Integers
\* A macro is inlined into the calling step, so two calls that assign x in one step break the labeling rule.
(* --algorithm macro_inlined_in_step {
  variables x = 0;
  macro Inc(v) { v := v + 1 }
  { L: Inc(x); Inc(x); }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
