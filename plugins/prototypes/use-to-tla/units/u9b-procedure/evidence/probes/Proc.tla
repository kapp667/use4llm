---- MODULE Proc ----
EXTENDS Integers, Sequences
(* --algorithm Proc
variables free = TRUE, n = 0;
procedure acquire()
begin
  Acq: await free;
       free := FALSE;
       return;
end procedure;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
procedure release()
begin
  Rel: free := TRUE;
       return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call acquire();
  Crit: call add(1);
  Leave: call release();
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "54cd5b27" /\ chksum(tla) = "92a75683")
CONSTANT defaultInitValue
VARIABLES pc, free, n, stack, k, t

vars == << pc, free, n, stack, k, t >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ free = TRUE
        /\ n = 0
        (* Procedure add *)
        /\ k = [ self \in ProcSet |-> defaultInitValue]
        /\ t = [ self \in ProcSet |-> 0]
        /\ stack = [self \in ProcSet |-> << >>]
        /\ pc = [self \in ProcSet |-> "Start"]

Acq(self) == /\ pc[self] = "Acq"
             /\ free
             /\ free' = FALSE
             /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
             /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]
             /\ UNCHANGED << n, k, t >>

acquire(self) == Acq(self)

Read(self) == /\ pc[self] = "Read"
              /\ t' = [t EXCEPT ![self] = n]
              /\ pc' = [pc EXCEPT ![self] = "Write"]
              /\ UNCHANGED << free, n, stack, k >>

Write(self) == /\ pc[self] = "Write"
               /\ n' = t[self] + k[self]
               /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
               /\ t' = [t EXCEPT ![self] = Head(stack[self]).t]
               /\ k' = [k EXCEPT ![self] = Head(stack[self]).k]
               /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]
               /\ free' = free

add(self) == Read(self) \/ Write(self)

Rel(self) == /\ pc[self] = "Rel"
             /\ free' = TRUE
             /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
             /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]
             /\ UNCHANGED << n, k, t >>

release(self) == Rel(self)

Start(self) == /\ pc[self] = "Start"
               /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "acquire",
                                                        pc        |->  "Crit" ] >>
                                                    \o stack[self]]
               /\ pc' = [pc EXCEPT ![self] = "Acq"]
               /\ UNCHANGED << free, n, k, t >>

Crit(self) == /\ pc[self] = "Crit"
              /\ /\ k' = [k EXCEPT ![self] = 1]
                 /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "add",
                                                          pc        |->  "Leave",
                                                          t         |->  t[self],
                                                          k         |->  k[self] ] >>
                                                      \o stack[self]]
              /\ t' = [t EXCEPT ![self] = 0]
              /\ pc' = [pc EXCEPT ![self] = "Read"]
              /\ UNCHANGED << free, n >>

Leave(self) == /\ pc[self] = "Leave"
               /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "release",
                                                        pc        |->  "Done" ] >>
                                                    \o stack[self]]
               /\ pc' = [pc EXCEPT ![self] = "Rel"]
               /\ UNCHANGED << free, n, k, t >>

Inc(self) == Start(self) \/ Crit(self) \/ Leave(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in ProcSet:  \/ acquire(self) \/ add(self)
                               \/ release(self))
           \/ (\E self \in {"p1", "p2"}: Inc(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
