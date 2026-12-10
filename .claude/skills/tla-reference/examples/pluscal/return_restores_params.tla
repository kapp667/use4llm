---- MODULE return_restores_params ----
EXTENDS Integers, Sequences
\* return restores the caller's values of the parameters: the callee's last value is gone.
(* --algorithm return_restores_params {
  variables seen = 0;
  procedure P(a) { p1: a := a + 10; p2: return }
  { m: call P(1); n: seen := a; }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == pc = "Done" => seen = defaultInitValue
====
