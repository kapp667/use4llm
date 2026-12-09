---- MODULE Choice ----
EXTENDS Integers, FiniteSets, TLC
CONSTANT Free
(* --algorithm Choice
variables x = 0, held = {};
process W \in {1, 2}
begin
  A: either await x > 0; x := x - 1 or x := x + 2 end either;
     with v \in Free \ held do held := held \union {v} end with;
end process
end algorithm *)
\* BEGIN TRANSLATION
VARIABLES pc, x, held

vars == << pc, x, held >>

ProcSet == ({1, 2})

Init == (* Global variables *)
        /\ x = 0
        /\ held = {}
        /\ pc = [self \in ProcSet |-> "A"]

A(self) == /\ pc[self] = "A"
           /\ \/ /\ x > 0
                 /\ x' = x - 1
              \/ /\ x' = x + 2
           /\ \E v \in Free \ held:
                held' = (held \union {v})
           /\ pc' = [pc EXCEPT ![self] = "Done"]

W(self) == A(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {1, 2}: W(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION
====
