---- MODULE Loop ----
EXTENDS Integers
(* --algorithm Loop
variables n = 0;
fair process Inc \in {"p1", "p2"}
variables k = 0;
begin
  Start: k := 0;
  Turn: while k < 2 do
    k := k + 1;
    n := n + 1;
  end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "31a2feaf" /\ chksum(tla) = "2d2e7cce")
VARIABLES pc, n, k

vars == << pc, n, k >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ n = 0
        (* Process Inc *)
        /\ k = [self \in {"p1", "p2"} |-> 0]
        /\ pc = [self \in ProcSet |-> "Start"]

Start(self) == /\ pc[self] = "Start"
               /\ k' = [k EXCEPT ![self] = 0]
               /\ pc' = [pc EXCEPT ![self] = "Turn"]
               /\ n' = n

Turn(self) == /\ pc[self] = "Turn"
              /\ IF k[self] < 2
                    THEN /\ k' = [k EXCEPT ![self] = k[self] + 1]
                         /\ n' = n + 1
                         /\ pc' = [pc EXCEPT ![self] = "Turn"]
                    ELSE /\ pc' = [pc EXCEPT ![self] = "Done"]
                         /\ UNCHANGED << n, k >>

Inc(self) == Start(self) \/ Turn(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == /\ Init /\ [][Next]_vars
        /\ \A self \in {"p1", "p2"} : WF_vars(Inc(self))

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
AllDone == <>(\A p \in {"p1", "p2"} : pc[p] = "Done")
====
