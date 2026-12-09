---- MODULE split_labels_race ----
EXTENDS Integers
\* The same increment split over two labels: the read and the write are two steps, so an update is lost.
(* --algorithm split_labels_race {
  variables x = 0;
  process (P \in {1, 2}) variables t = 0; {
    Read:  t := x;
    Write: x := t + 1
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == (\A p \in ProcSet : pc[p] = "Done") => x = 2
====
