---- MODULE translation_names ----
EXTENDS Integers
\* Names the translation defines: a label of a process set takes self, a label of a single process does not.
(* --algorithm translation_names {
  variables n = 0;
  process (P = "p") { Put: n := n + 2 }
  process (C \in {"c1", "c2"}) { Get: await n > 0; n := n - 1 }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
\* SANY checks the arity of each name below: Put has no argument, Get takes self.
Refs == P \/ Put \/ C("c1") \/ Get("c1") \/ Terminating \/ UNCHANGED vars
Inv == ProcSet = {"p", "c1", "c2"} /\ pc \in [ProcSet -> {"Put", "Get", "Done"}]
Live == Termination
====
