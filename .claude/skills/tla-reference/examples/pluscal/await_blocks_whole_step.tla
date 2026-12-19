---- MODULE await_blocks_whole_step ----
EXTENDS Integers
\* The assignment before a false await is part of the blocked step: it never happens.
(* --algorithm await_blocks_whole_step {
  variables x = 0, y = 0;
  { L: x := 1; await y > 0; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
