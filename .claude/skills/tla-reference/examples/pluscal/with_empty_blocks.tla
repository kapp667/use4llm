---- MODULE with_empty_blocks ----
EXTENDS Integers
\* with over an empty set has no choice, so the step is disabled, like a false await.
(* --algorithm with_empty_blocks {
  variables x = 0;
  { a: with (v \in {}) { x := v } }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
