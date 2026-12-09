---- MODULE procedure_stack ----
EXTENDS Integers, Sequences
\* call pushes a frame on stack, return pops it; results go through a global variable.
(* --algorithm procedure_stack {
  variables r = 1;
  procedure Fact(n) {
    f: if (n > 1) { r := r * n; call Fact(n - 1); return } else { return }
  }
  { m: call Fact(4); }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == pc = "Done" => (r = 24 /\ stack = << >>)
====
