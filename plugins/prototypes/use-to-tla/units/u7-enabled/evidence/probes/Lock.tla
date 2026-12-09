---- MODULE Lock ----
EXTENDS Integers, TLC
(* --algorithm Lock
variables free = TRUE, n = 0;
process W \in {"p1", "p2"}
begin
  Acq: await free; free := FALSE;
  Crit: either await n = 0; with v \in {5, 7, 9} do await v > 8; n := v end with
        or await n = 1; n := 0
        end either;
  Rel: free := TRUE;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
VARIABLES pc, free, n

vars == << pc, free, n >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ free = TRUE
        /\ n = 0
        /\ pc = [self \in ProcSet |-> "Acq"]

Acq(self) == /\ pc[self] = "Acq"
             /\ free
             /\ free' = FALSE
             /\ pc' = [pc EXCEPT ![self] = "Crit"]
             /\ n' = n

Crit(self) == /\ pc[self] = "Crit"
              /\ \/ /\ n = 0
                    /\ \E v \in {5, 7, 9}:
                         /\ v > 8
                         /\ n' = v
                 \/ /\ n = 1
                    /\ n' = 0
              /\ pc' = [pc EXCEPT ![self] = "Rel"]
              /\ free' = free

Rel(self) == /\ pc[self] = "Rel"
             /\ free' = TRUE
             /\ pc' = [pc EXCEPT ![self] = "Done"]
             /\ n' = n

W(self) == Acq(self) \/ Crit(self) \/ Rel(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: W(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION
\* One line per distinct state: the state and ENABLED of each process action.
Show == PrintT(<<pc["p1"], pc["p2"], n, free, ENABLED W("p1"), ENABLED W("p2")>>)
====
