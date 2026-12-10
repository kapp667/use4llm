---- MODULE LockFail ----
\* Judge of U7b: the U7 lock where step Rel assigns through other[self], which is undefined.
\* USE fails that assignment and undoes the step. In TLA+ an action whose value is undefined
\* there is no transition, written as the guard other[self] \in Locks before the assignment.
EXTENDS Integers, TLC
Locks == {"l"}
NoLock == "none"
(* --algorithm LockFail
variables free = TRUE, n = 0, other = [w \in {"p1", "p2"} |-> NoLock];
process W \in {"p1", "p2"}
begin
  Acq: await free; free := FALSE;
  Crit: either await n = 0; with v \in {5, 7, 9} do await v > 8; n := v end with
        or await n = 1; n := 0
        end either;
  Rel: await other[self] \in Locks; free := TRUE;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
VARIABLES pc, free, n, other

vars == << pc, free, n, other >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ free = TRUE
        /\ n = 0
        /\ other = [w \in {"p1", "p2"} |-> NoLock]
        /\ pc = [self \in ProcSet |-> "Acq"]

Acq(self) == /\ pc[self] = "Acq"
             /\ free
             /\ free' = FALSE
             /\ pc' = [pc EXCEPT ![self] = "Crit"]
             /\ UNCHANGED << n, other >>

Crit(self) == /\ pc[self] = "Crit"
              /\ \/ /\ n = 0
                    /\ \E v \in {5, 7, 9}:
                         /\ v > 8
                         /\ n' = v
                 \/ /\ n = 1
                    /\ n' = 0
              /\ pc' = [pc EXCEPT ![self] = "Rel"]
              /\ UNCHANGED << free, other >>

Rel(self) == /\ pc[self] = "Rel"
             /\ other[self] \in Locks
             /\ free' = TRUE
             /\ pc' = [pc EXCEPT ![self] = "Done"]
             /\ UNCHANGED << n, other >>

W(self) == Acq(self) \/ Crit(self) \/ Rel(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: W(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION
Show == PrintT(<<pc["p1"], pc["p2"], n, free, ENABLED W("p1"), ENABLED W("p2")>>)
SomeoneCanMove == ENABLED W("p1") \/ ENABLED W("p2")
====
