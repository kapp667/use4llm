---- MODULE sets ----
EXTENDS Naturals, FiniteSets, TLC
VARIABLE v
ASSUME PrintT(<<"subset", SUBSET {1, 2}>>)
ASSUME PrintT(<<"union", UNION {{1}, {2, 3}}>>)
ASSUME PrintT(<<"forall-empty", \A e \in {} : FALSE>>)
ASSUME PrintT(<<"exists-empty", \E e \in {} : TRUE>>)
ASSUME PrintT(<<"card", Cardinality({1, 1, 2})>>)
ASSUME PrintT(<<"map", {e % 2 : e \in 1..4}>>)
ASSUME PrintT(<<"filter", {e \in 1..4 : e > 2}>>)
ASSUME PrintT(<<"fnset", Cardinality([{1, 2} -> {"a", "b", "c"}])>>)
ASSUME PrintT(<<"rcdset", [a : {1, 2}, b : {"x"}]>>)
Init == v = 0
Next == UNCHANGED v
====
