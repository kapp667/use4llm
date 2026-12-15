---- MODULE ChoiceJudge ----
\* Hand-written PlusCal judge of n-2 (inventory 1.17), on models/b/u4a-choice.use: two workers, ordered by
\* name (Worker_1 is 1, Worker_2 is 2), each runs one step A: an either branch, then a with over free \ held.
EXTENDS Integers, TLC
(* --algorithm Choice
variables x = 0, free = {1, 2}, held = {};
process w \in {1, 2}
begin
A: either await x > 0; x := x - 1; or x := x + 2; end either;
   with v \in free \ held do held := held \cup {v}; end with;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "4c339ac6" /\ chksum(tla) = "5c2a4754")
VARIABLES pc, x, free, held

vars == << pc, x, free, held >>

ProcSet == ({1, 2})

Init == (* Global variables *)
        /\ x = 0
        /\ free = {1, 2}
        /\ held = {}
        /\ pc = [self \in ProcSet |-> "A"]

A(self) == /\ pc[self] = "A"
           /\ \/ /\ x > 0
                 /\ x' = x - 1
              \/ /\ x' = x + 2
           /\ \E v \in free \ held:
                held' = (held \cup {v})
           /\ pc' = [pc EXCEPT ![self] = "Done"]
           /\ free' = free

w(self) == A(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {1, 2}: w(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
