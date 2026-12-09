---- MODULE either_disabled_branch ----
EXTENDS Integers
\* A branch of either whose await is false is not taken; the other branch runs.
(* --algorithm either_disabled_branch {
  variables x = 0;
  { a: either { await FALSE; x := 1 } or { x := 2 } }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Inv == x /= 1
====
