---- MODULE assert_before_await ----
EXTENDS Integers, TLC
\* The step can never run, since its await is false, yet TLC reports the assert placed before it.
(* --algorithm assert_before_await {
  variables x = 0;
  { a: assert x = 1; await x = 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
