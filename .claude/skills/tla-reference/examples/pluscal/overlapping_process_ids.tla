---- MODULE overlapping_process_ids ----
EXTENDS Integers
\* Ids 1..2 and 2..3 overlap. pc[2] starts at the label of A, so B never runs for 2, with no error.
(* --algorithm overlapping_process_ids {
  variables x = 0, y = 0;
  process (A \in {1, 2}) { a: x := x + 1 }
  process (B \in {2, 3}) { b: y := y + 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == (\A p \in ProcSet : pc[p] = "Done") => (x = 2 /\ y = 1)
====
