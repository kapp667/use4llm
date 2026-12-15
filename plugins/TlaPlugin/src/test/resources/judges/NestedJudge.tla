---- MODULE NestedJudge ----
\* Hand-written PlusCal judge of claim C11, on nested-with-in-either.use: two workers, ordered by name, each runs one
\* step A: an either whose first branch opens with an await and holds a with over free \ held, and whose second
\* branch adds 1 to x.
EXTENDS Integers, TLC
(* --algorithm Nested
variables x = 0, free = {1, 2}, held = {};
process w \in {1, 2}
begin
A: either await x > 0; with v \in free \ held do held := held \cup {v}; end with;
   or x := x + 1;
   end either;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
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
                 /\ \E v \in free \ held:
                      held' = (held \cup {v})
                 /\ x' = x
              \/ /\ x' = x + 1
                 /\ held' = held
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
