---- MODULE StepsSample ----
\* generated sample, written by hand from the U3 emission rules. USE model:
\*   @tla(objects="1", step="new") class C  n : Integer, b : Boolean init: true
\*   @tla(step="call") op_mix() begin
\*     if self.b then self.n := 1 else end;
\*     assert self.n <> 2, 'n is not 2';
\*     declare d : D; d := new D; insert (self, d) into CD
\*   end
\*   @tla(step="call") op_flip() begin self.b := false; self.n := 2 end   -- then op_mix fails its assert
\*   @tla(objects="2") class D;  association CD between C[*] role cs D[0..1] role ds end
EXTENDS Integers, Sequences, FiniteSets, TLC

CONSTANTS Undef, C_1, D_1, D_2

C_Pool == <<C_1>>
D_Pool == <<D_1, D_2>>

FirstFree(pool, alive) == pool[CHOOSE i \in 1..Len(pool) : (pool[i] \notin alive) /\ (\A j \in 1..(i - 1) : pool[j] \in alive)]

VARIABLES C, C_n, C_b, D, CD

vars == <<C, C_n, C_b, D, CD>>

Init == (C = {}) /\ (C_n = [o \in {C_Pool[i] : i \in 1..Len(C_Pool)} |-> Undef]) /\ (C_b = [o \in {C_Pool[i] : i \in 1..Len(C_Pool)} |-> Undef]) /\ (D = {}) /\ (CD = {})

C_new == (({C_Pool[i] : i \in 1..Len(C_Pool)} \ C) # {}) /\ (LET o == FirstFree(C_Pool, C) IN ((C' = (C \cup {o})) /\ (C_n' = [C_n EXCEPT ![o] = Undef]) /\ (C_b' = [C_b EXCEPT ![o] = TRUE]) /\ (UNCHANGED <<D, CD>>)))

C_op_mix == \E self \in C : (IF (C_b[self] = TRUE) THEN (LET C_n_1 == [C_n EXCEPT ![self] = 1] IN (Assert(((IF (C_n_1[self] = Undef) THEN Undef ELSE (C_n_1[self] # 2)) = TRUE), "C::op_mix: assertion 'n is not 2' failed") /\ (LET d_1 == D IN (Assert(((D \cup {}) # {D_Pool[i] : i \in 1..Len(D_Pool)}), "C::op_mix: the pool of D (objects=2) is full") /\ (LET d_2 == FirstFree(D_Pool, D) IN (LET D_1x == (D \cup {d_2}) IN (LET CD_1 == (CD \cup {<<self, d_2>>}) IN ((C_n' = C_n_1) /\ (D' = D_1x) /\ (CD' = CD_1) /\ (UNCHANGED <<C, C_b>>))))))))) ELSE (Assert(((IF (C_n[self] = Undef) THEN Undef ELSE (C_n[self] # 2)) = TRUE), "C::op_mix: assertion 'n is not 2' failed") /\ (Assert((D # {D_Pool[i] : i \in 1..Len(D_Pool)}), "C::op_mix: the pool of D (objects=2) is full") /\ (LET d_2 == FirstFree(D_Pool, D) IN ((D' = (D \cup {d_2})) /\ (CD' = (CD \cup {<<self, d_2>>})) /\ (UNCHANGED <<C, C_n, C_b>>))))))

C_op_flip == \E self \in C : (LET C_b_1 == [C_b EXCEPT ![self] = FALSE] IN (LET C_n_1 == [C_n EXCEPT ![self] = 2] IN ((C_b' = C_b_1) /\ (C_n' = C_n_1) /\ (UNCHANGED <<C, D, CD>>))))

Next == C_new \/ C_op_mix \/ C_op_flip

Spec == Init /\ [][Next]_vars

CD_ds_mult == \A x \in C : (Cardinality({y \in D : <<x, y>> \in CD}) <= 1)
====
