---- MODULE Nest ----
EXTENDS Integers, Sequences, TLC
(* --algorithm Nest
variables n = 0;
procedure inner(k)
begin
  I1: n := n + k;
      return;
end procedure;
procedure outer(k2)
begin
  O1: call inner(k2);
  O2: n := n + 10;
      return;
end procedure;
process P \in {"p1", "p2"}
variables j = 0;
begin
  S: j := 0;
  L: while j < 2 do
       j := j + 1;
       call outer(1);
     end while;
  A: call inner(2);
     goto Z;
  Y: n := 99;
  Z: j := 5;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "1b806bba" /\ chksum(tla) = "1a0621a6")
CONSTANT defaultInitValue
VARIABLES pc, n, stack, k, k2, j

vars == << pc, n, stack, k, k2, j >>

ProcSet == ({"p1", "p2"})

Init == (* Global variables *)
        /\ n = 0
        (* Procedure inner *)
        /\ k = [ self \in ProcSet |-> defaultInitValue]
        (* Procedure outer *)
        /\ k2 = [ self \in ProcSet |-> defaultInitValue]
        (* Process P *)
        /\ j = [self \in {"p1", "p2"} |-> 0]
        /\ stack = [self \in ProcSet |-> << >>]
        /\ pc = [self \in ProcSet |-> "S"]

I1(self) == /\ pc[self] = "I1"
            /\ n' = n + k[self]
            /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
            /\ k' = [k EXCEPT ![self] = Head(stack[self]).k]
            /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]
            /\ UNCHANGED << k2, j >>

inner(self) == I1(self)

O1(self) == /\ pc[self] = "O1"
            /\ /\ k' = [k EXCEPT ![self] = k2[self]]
               /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "inner",
                                                        pc        |->  "O2",
                                                        k         |->  k[self] ] >>
                                                    \o stack[self]]
            /\ pc' = [pc EXCEPT ![self] = "I1"]
            /\ UNCHANGED << n, k2, j >>

O2(self) == /\ pc[self] = "O2"
            /\ n' = n + 10
            /\ pc' = [pc EXCEPT ![self] = Head(stack[self]).pc]
            /\ k2' = [k2 EXCEPT ![self] = Head(stack[self]).k2]
            /\ stack' = [stack EXCEPT ![self] = Tail(stack[self])]
            /\ UNCHANGED << k, j >>

outer(self) == O1(self) \/ O2(self)

S(self) == /\ pc[self] = "S"
           /\ j' = [j EXCEPT ![self] = 0]
           /\ pc' = [pc EXCEPT ![self] = "L"]
           /\ UNCHANGED << n, stack, k, k2 >>

L(self) == /\ pc[self] = "L"
           /\ IF j[self] < 2
                 THEN /\ j' = [j EXCEPT ![self] = j[self] + 1]
                      /\ /\ k2' = [k2 EXCEPT ![self] = 1]
                         /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "outer",
                                                                  pc        |->  "L",
                                                                  k2        |->  k2[self] ] >>
                                                              \o stack[self]]
                      /\ pc' = [pc EXCEPT ![self] = "O1"]
                 ELSE /\ pc' = [pc EXCEPT ![self] = "A"]
                      /\ UNCHANGED << stack, k2, j >>
           /\ UNCHANGED << n, k >>

A(self) == /\ pc[self] = "A"
           /\ /\ k' = [k EXCEPT ![self] = 2]
              /\ stack' = [stack EXCEPT ![self] = << [ procedure |->  "inner",
                                                       pc        |->  "Z",
                                                       k         |->  k[self] ] >>
                                                   \o stack[self]]
           /\ pc' = [pc EXCEPT ![self] = "I1"]
           /\ UNCHANGED << n, k2, j >>

Y(self) == /\ pc[self] = "Y"
           /\ n' = 99
           /\ pc' = [pc EXCEPT ![self] = "Z"]
           /\ UNCHANGED << stack, k, k2, j >>

Z(self) == /\ pc[self] = "Z"
           /\ j' = [j EXCEPT ![self] = 5]
           /\ pc' = [pc EXCEPT ![self] = "Done"]
           /\ UNCHANGED << n, stack, k, k2 >>

P(self) == S(self) \/ L(self) \/ A(self) \/ Y(self) \/ Z(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in ProcSet: inner(self) \/ outer(self))
           \/ (\E self \in {"p1", "p2"}: P(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
