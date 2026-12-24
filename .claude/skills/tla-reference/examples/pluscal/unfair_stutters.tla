---- MODULE unfair_stutters ----
EXTENDS Integers
\* Without fair, Spec has no fairness: the algorithm may stop forever, so Termination fails.
(* --algorithm unfair_stutters {
  variables x = 0;
  { a: x := 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
