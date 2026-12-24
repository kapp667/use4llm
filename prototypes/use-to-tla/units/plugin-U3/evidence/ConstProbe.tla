---- MODULE ConstProbe ----
\* generated sample, written by hand from the U3 emission rules
EXTENDS Integers, Sequences, FiniteSets, TLC

CONSTANTS Undef, Counter_1, N, K

Counter_Pool == <<Counter_1>>

FirstFree(pool, alive) == pool[CHOOSE i \in 1..Len(pool) : (pool[i] \notin alive) /\ (\A j \in 1..(i - 1) : pool[j] \in alive)]

UOr(a, b) == IF (a = TRUE) \/ (b = TRUE) THEN TRUE ELSE IF (a = FALSE) /\ (b = FALSE) THEN FALSE ELSE Undef

ASSUME Positive == ((IF (N = Undef) THEN Undef ELSE (N > 0)) = TRUE)
ASSUME InRange == ((\A k \in K : (k <= N)) = TRUE)

VARIABLES Counter, Counter_n

vars == <<Counter, Counter_n>>

Init == (Counter = {}) /\ (Counter_n = [o \in {Counter_Pool[i] : i \in 1..Len(Counter_Pool)} |-> Undef])

Counter_new == (({Counter_Pool[i] : i \in 1..Len(Counter_Pool)} \ Counter) # {}) /\ (LET o == FirstFree(Counter_Pool, Counter) IN ((Counter' = (Counter \cup {o})) /\ (Counter_n' = [Counter_n EXCEPT ![o] = 0])))

Counter_tick == \E self \in Counter : (((IF (Counter_n[self] = Undef) THEN Undef ELSE (Counter_n[self] < N)) = TRUE) /\ (LET Counter_n_1 == [Counter_n EXCEPT ![self] = (IF (Counter_n[self] = Undef) THEN Undef ELSE (Counter_n[self] + 1))] IN ((Counter_n' = Counter_n_1) /\ (UNCHANGED <<Counter>>))))

Next == Counter_new \/ Counter_tick

Spec == Init /\ [][Next]_vars

Listed == \A self \in Counter :
  (UOr(UOr((IF (Counter_n[self] = Undef) THEN Undef ELSE (Counter_n[self] = 0)),
           (IF (Counter_n[self] = Undef) THEN Undef ELSE (Counter_n[self] \in K))),
       (IF (Counter_n[self] = Undef) THEN Undef ELSE (Counter_n[self] = N))) = TRUE)
====
