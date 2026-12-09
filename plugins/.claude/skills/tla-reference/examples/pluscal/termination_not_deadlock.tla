---- MODULE termination_not_deadlock ----
EXTENDS Integers
\* A finished algorithm is not reported as a deadlock: the translation adds a Terminating disjunct.
(* --fair algorithm termination_not_deadlock {
  variables x = 0;
  { a: x := 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
