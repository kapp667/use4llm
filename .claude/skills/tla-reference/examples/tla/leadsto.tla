---- MODULE leadsto ----
EXTENDS Naturals
VARIABLES req, ack
vars == <<req, ack>>
Init == req = FALSE /\ ack = FALSE
Ask == ~req /\ req' = TRUE /\ UNCHANGED ack
Answer == req /\ ~ack /\ ack' = TRUE /\ UNCHANGED req
Next == Ask \/ Answer
Spec == Init /\ [][Next]_vars /\ WF_vars(Ask)
Served == req ~> ack
====
