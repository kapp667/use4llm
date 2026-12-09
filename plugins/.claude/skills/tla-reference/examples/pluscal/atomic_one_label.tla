---- MODULE atomic_one_label ----
EXTENDS Integers
\* Each process does x := x + 1 in one labelled step, so no interleaving can lose an update.
(* --algorithm atomic_one_label {
  variables x = 0;
  process (P \in {1, 2}) { Inc: x := x + 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == (\A p \in ProcSet : pc[p] = "Done") => x = 2
====
