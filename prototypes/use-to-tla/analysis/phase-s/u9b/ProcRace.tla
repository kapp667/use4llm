---- MODULE ProcRace ----
EXTENDS Integers, Sequences
(* --algorithm ProcRace
variables n = 0;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call add(1);
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "e07722f2" /\ chksum(tla) = "860576e7")
CONSTANT defaultInitValue
VARIABLES pc, n, stack, k, t

vars == << pc, n, stack, k, t >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ n = 0
        (* Procedure add *)
        /\ k = [ self \in ProcSet |-> defaultInitValue]
        /\ t = [ self \in ProcSet |-> 0]
        /\ stack = [self \in ProcSet |-> << >>]
        /\ pc = [self \in ProcSet |-> "Start"]

Read(self) == /\ pc[self] = "Read"
              /\ t' = [t EXCEPT ![self] = n]
              /\ pc' = [pc EXCEPT ![self] = "Write"]
              /\ UNCHANGED << n, stack, k >>

Write(self) == /\ pc[self] = "Write"
               /\ n' = t[self] + k[self]
               /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
               /\ t' = [t EXCEPT ![self] = Head(stack[self]).t]
               /\ k' = [k EXCEPT ![self] = Head(stack[self]).k]
               /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]

add(self) == Read(self) \/ Write(self)

Start(self) == /\ pc[self] = "Start"
               /\ /\ k' = [k EXCEPT ![self] = 1]
                  /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "add",
                                                           pc        |->  "Done",
                                                           t         |->  t[self],
                                                           k         |->  k[self] ] >>
                                                       \o stack[self]]
               /\ t' = [t EXCEPT ![self] = 0]
               /\ pc' = [pc EXCEPT ![self] = "Read"]
               /\ n' = n

Inc(self) == Start(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in ProcSet: add(self))
           \/ (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
