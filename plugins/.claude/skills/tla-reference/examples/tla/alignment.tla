---- MODULE alignment ----
EXTENDS TLC
VARIABLE v
Left == /\ FALSE
        /\ TRUE
     \/ TRUE
Right == /\ FALSE
         /\ TRUE
            \/ TRUE
ASSUME PrintT(<<"alignment", Left, Right>>)
Init == v = 0
Next == UNCHANGED v
====
