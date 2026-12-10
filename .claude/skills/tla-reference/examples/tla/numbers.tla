---- MODULE numbers ----
EXTENDS Integers, TLC
VARIABLE v
ASSUME PrintT(<<"div", (-7) \div 2>>)
ASSUME PrintT(<<"mod", (-7) % 2>>)
ASSUME PrintT(<<"div-no-parens", -7 \div 2>>)
ASSUME PrintT(<<"mod-no-parens", -7 % 2>>)
Init == v = 0
Next == UNCHANGED v
====
