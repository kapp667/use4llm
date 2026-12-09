---- MODULE Locked ----
EXTENDS Integers
(* --algorithm Locked
variables n = 0, free = TRUE;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Acq: await free; free := FALSE;
  Read: t := n;
  Write: n := t + 1;
  Rel: free := TRUE;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "8aefc2b7" /\ chksum(tla) = "6558a197")
VARIABLES pc, n, free, t

vars == << pc, n, free, t >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ n = 0
        /\ free = TRUE
        (* Process Inc *)
        /\ t = [self \in {"p1", "p2"} |-> 0]
        /\ pc = [self \in ProcSet |-> "Acq"]

Acq(self) == /\ pc[self] = "Acq"
             /\ free
             /\ free' = FALSE
             /\ pc' = [pc EXCEPT ![self] = "Read"]
             /\ UNCHANGED << n, t >>

Read(self) == /\ pc[self] = "Read"
              /\ t' = [t EXCEPT ![self] = n]
              /\ pc' = [pc EXCEPT ![self] = "Write"]
              /\ UNCHANGED << n, free >>

Write(self) == /\ pc[self] = "Write"
               /\ n' = t[self] + 1
               /\ pc' = [pc EXCEPT ![self] = "Rel"]
               /\ UNCHANGED << free, t >>

Rel(self) == /\ pc[self] = "Rel"
             /\ free' = TRUE
             /\ pc' = [pc EXCEPT ![self] = "Done"]
             /\ UNCHANGED << n, t >>

Inc(self) == Acq(self) \/ Read(self) \/ Write(self) \/ Rel(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
