---- MODULE PowersetJudge ----
\* The hand-written judge of unit U1: what SUBSET and Cardinality give for the sets of u1.use. Each
\* ASSUME is an invariant of u1.use that USE's check reports as true.
EXTENDS Integers, FiniteSets, TLC

VARIABLE x
Init == x = 0
Next == x' = x
Spec == Init /\ [][Next]_x

ASSUME Cardinality(SUBSET {1, 2, 3}) = 8
ASSUME Cardinality(SUBSET {1, 2, 3, 4}) = 16
ASSUME Cardinality(SUBSET {1}) = 2
ASSUME Cardinality(SUBSET {}) = 1
ASSUME {} \in SUBSET {1, 2}
ASSUME {1, 2} \in SUBSET {1, 2}
ASSUME {3} \notin SUBSET {1, 2}
ASSUME \E s \in SUBSET {1, 2, 3} : Cardinality(s) = 2 /\ 3 \in s
ASSUME ~(\E s \in SUBSET {1, 2, 3} : Cardinality(s) = 4)
ASSUME \A s \in SUBSET {1, 2, 3} : s \subseteq {1, 2, 3}
ASSUME ~(\A s \in SUBSET {1, 2} : 1 \in s)
ASSUME SUBSET {1, 2} = {{}, {1}, {2}, {1, 2}}
ASSUME {s \in SUBSET {1, 2, 3} : Cardinality(s) = 2} = {{1, 2}, {1, 3}, {2, 3}}
ASSUME Cardinality(SUBSET {{1}, {2}}) = 4
ASSUME Cardinality(SUBSET (1..16)) = 65536
\* The law the unit rests on: the size of the power set is 2^n, for every n the limit allows.
ASSUME \A n \in 0..10 : Cardinality(SUBSET (1..n)) = 2 ^ n
====
