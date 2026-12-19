---- MODULE functions ----
EXTENDS Naturals, TLC
VARIABLE v
f == [i \in 1..2 |-> i * 10]
r == [a |-> 1, b |-> 2]
ASSUME PrintT(<<"except-outside", [f EXCEPT ![3] = 99] = f>>)
ASSUME PrintT(<<"except-at", [f EXCEPT ![2] = @ + 1]>>)
ASSUME PrintT(<<"record-is-fn", r = ("a" :> 1 @@ "b" :> 2)>>)
ASSUME PrintT(<<"record-domain", DOMAIN r>>)
ASSUME PrintT(<<"tuple-is-fn", <<10, 20>> = f>>)
ASSUME PrintT(<<"empty-fn", <<>> = [e \in {} |-> 0]>>)
ASSUME PrintT(<<"merge-left", ("k" :> 1 @@ "k" :> 2)["k"]>>)
ASSUME PrintT(<<"record-except", [r EXCEPT !.a = 5]>>)
Init == v = 0
Next == UNCHANGED v
====
