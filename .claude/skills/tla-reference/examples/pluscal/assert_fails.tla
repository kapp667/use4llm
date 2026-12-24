---- MODULE assert_fails ----
EXTENDS Integers, TLC
(* --algorithm assert_fails {
  variables x = 0;
  { a: x := 1; assert x = 2 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
