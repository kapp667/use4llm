---- MODULE sequential_reads_new_value ----
EXTENDS Integers
\* Inside one step a statement reads the value an earlier statement assigned; a defined operator does not.
(* --algorithm sequential_reads_new_value {
  variables x = 0, y = 0, z = 0, a1 = 1, b1 = 2, a2 = 1, b2 = 2;
  define { Dx == x }
  {
    L: x := 1; y := x + 1; z := Dx;
    S: a1 := b1 || b1 := a1;
       a2 := b2; b2 := a2;
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Final == pc = "Done" => /\ y = 2 /\ z = 0 /\ a1 = 2 /\ b1 = 1 /\ a2 = 2 /\ b2 = 2
====
