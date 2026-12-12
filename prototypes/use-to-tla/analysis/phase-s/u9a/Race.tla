---- MODULE Race ----
EXTENDS Integers
(* --algorithm Race
variables n = 0;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Read: t := n;
  Write: n := t + 1;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "6cb88717" /\ chksum(tla) = "b4895f1a")
VARIABLES pc, n, t

vars == << pc, n, t >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ n = 0
        (* Process Inc *)
        /\ t = [self \in {"p1", "p2"} |-> 0]
        /\ pc = [self \in ProcSet |-> "Read"]

Read(self) == /\ pc[self] = "Read"
              /\ t' = [t EXCEPT ![self] = n]
              /\ pc' = [pc EXCEPT ![self] = "Write"]
              /\ n' = n

Write(self) == /\ pc[self] = "Write"
               /\ n' = t[self] + 1
               /\ pc' = [pc EXCEPT ![self] = "Done"]
               /\ t' = t

Inc(self) == Read(self) \/ Write(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
