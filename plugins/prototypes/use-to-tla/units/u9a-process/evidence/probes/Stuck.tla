---- MODULE Stuck ----
EXTENDS Integers
(* --algorithm Stuck
variables free = TRUE;
process Inc \in {"p1", "p2"}
begin
  Acq: await free; free := FALSE;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "8669d58f" /\ chksum(tla) = "e0a396b7")
VARIABLES pc, free

vars == << pc, free >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ free = TRUE
        /\ pc = [self \in ProcSet |-> "Acq"]

Acq(self) == /\ pc[self] = "Acq"
             /\ free
             /\ free' = FALSE
             /\ pc' = [pc EXCEPT ![self] = "Done"]

Inc(self) == Acq(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
