---- MODULE sequences ----
EXTENDS Naturals, Sequences, Bags, TLC
VARIABLE v
s == <<"a", "b", "c">>
ASSUME PrintT(<<"first", s[1]>>)
ASSUME PrintT(<<"subseq-empty", SubSeq(s, 3, 2)>>)
ASSUME PrintT(<<"append", Append(s, "d")>>)
ASSUME PrintT(<<"concat", <<1>> \o <<2>>>>)
ASSUME PrintT(<<"tail", Tail(s)>>)
ASSUME PrintT(<<"select", SelectSeq(<<1, 2, 3, 4>>, LAMBDA e : e % 2 = 0)>>)
ASSUME PrintT(<<"in-seq", <<1, 2>> \in Seq(Nat)>>)
ASSUME PrintT(<<"bag", SetToBag({"x"}) (+) SetToBag({"x"})>>)
ASSUME PrintT(<<"bagtoset", BagToSet(SetToBag({"x"}) (+) SetToBag({"x"}))>>)
Init == v = 0
Next == UNCHANGED v
====
