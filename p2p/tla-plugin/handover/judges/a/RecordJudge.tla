---- MODULE RecordJudge ----
\* The hand-written judge of unit S2: a record-valued variable stepped like C::inc, and the values
\* of the other invariants of s2.use stated with records, record sets and the Cartesian product \X.
\* Each invariant of Inv is an invariant of s2.use that USE's check reports as true in every
\* reachable state. USE's Set(Tuple(first, second)) is the record set [first : A, second : B]; the
\* ASSUME on Prod relates it to \X.
EXTENDS Integers, Sequences, FiniteSets

VARIABLE t
Init == t = [lo |-> 1, hi |-> 5]
Inc == t.lo < 3 /\ t' = [lo |-> t.lo + 1, hi |-> t.hi]
Next == Inc
Spec == Init /\ [][Next]_t

Prod(A, B) == [first : A, second : B]

Inv ==
  /\ t.lo >= 1 /\ t.lo <= 3
  /\ t.hi = 5
  /\ t = [lo |-> t.lo, hi |-> 5]
  /\ t # [lo |-> 5, hi |-> t.lo]
  /\ [lo |-> 1, hi |-> 2].lo = 1
  /\ [lo |-> 1, hi |-> 2].hi = 2
  /\ [lo |-> 1, hi |-> 2] = [lo |-> 1, hi |-> 2]
  /\ [lo |-> 1, hi |-> 2] # [lo |-> 2, hi |-> 1]
  /\ Cardinality({[a |-> 1], [a |-> 1], [a |-> 2]}) = 2
  /\ [a |-> 1, b |-> "x"] \in {[a |-> 1, b |-> "x"]}
  /\ [a |-> 1, b |-> "y"] \notin {[a |-> 1, b |-> "x"]}

\* The product, in every reachable state of the spec, and as an ASSUME.
ASSUME Cardinality(Prod({1, 2}, {3, 4})) = 4
ASSUME [first |-> 2, second |-> 3] \in Prod({1, 2}, {3})
ASSUME \A p \in Prod({1, 2}, {3}) : p.second = 3 /\ p.first >= 1
ASSUME [first |-> 2, second |-> 1] \notin Prod({1}, {2})
ASSUME Prod({}, {3}) = {}
ASSUME Cardinality(Prod({1}, {2})) = 1
\* \X gives sequences, USE gives records: the same pairs in the other representation.
ASSUME Prod({1, 2}, {3, 4}) = {[first |-> p[1], second |-> p[2]] : p \in {1, 2} \X {3, 4}}
====
