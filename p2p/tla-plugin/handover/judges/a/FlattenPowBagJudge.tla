---- MODULE FlattenPowBagJudge ----
\* The hand-written judge of unit S3: an integer variable stepped like C::inc, and the values of
\* the other invariants of s3.use stated with UNION, the integer power ^ and the Bags module. Each
\* invariant of Inv is an invariant of s3.use that USE's check reports as true in every reachable
\* state. USE's pow is a Real; floor and round of the power of two Integers is the Integer power.
EXTENDS Integers, Sequences, FiniteSets, Bags

VARIABLE n
Init == n = 0
Inc == n < 2 /\ n' = n + 1
Next == Inc
Spec == Init /\ [][Next]_n

\* TLC rejects 0 ^ 0, which USE's Math.pow gives as 1.
Pow(a, b) == IF b = 0 THEN 1 ELSE a ^ b

SeqElems(s) == {s[i] : i \in 1..Len(s)}

BagB11 == SetToBag({1}) (+) SetToBag({1})
BagB112 == BagB11 (+) SetToBag({2})

Inv ==
  /\ n >= 0 /\ n <= 2
  /\ UNION {{1, 2}, {2, 3}} = {1, 2, 3}
  /\ Cardinality(UNION {{1, 2}, {2, 3}}) = 3
  /\ UNION {SeqElems(<<1, 2>>), SeqElems(<<2, 3>>)} = {1, 2, 3}
  /\ UNION {DOMAIN BagB11, DOMAIN SetToBag({2})} = {1, 2}
  /\ UNION {{x \in {1} : x > 1}} = {}
  /\ UNION {{n}, {n + 1}} = {n, n + 1}
  /\ 2 ^ 3 = 8
  /\ 3 ^ 2 = 9
  /\ 5 ^ 0 = 1
  /\ Pow(0, 0) = 1
  /\ 1 ^ 7 = 1
  /\ (-2) ^ 3 = -8
  /\ n ^ 2 = n * n
  /\ 2 ^ n = IF n = 0 THEN 1 ELSE IF n = 1 THEN 2 ELSE 4
  /\ CopiesIn(1, BagB112) = 2
  /\ BagCardinality(BagB112) = 3
  /\ BagCardinality(EmptyBag) = 0
  /\ BagCardinality(SetToBag(1..3)) = 3
  /\ CopiesIn(2, SetToBag(1..3) (+) SetToBag({2})) = 2
  /\ SetToBag({1, 2}) = SetToBag({2, 1})
  /\ (SetToBag({1}) (+) SetToBag({1})) # SetToBag({1})
  /\ CopiesIn(1, SetToBag({1}) (+) SetToBag({1})) = 2
  /\ BagCardinality(BagB11 (+) SetToBag({1}) (+) SetToBag({2})) = 4
  /\ CopiesIn(1, SetToBag({1}) (+) SetToBag({1, 2})) = 2
  /\ CopiesIn(n, SetToBag({n}) (+) SetToBag({n})) = 2
====
