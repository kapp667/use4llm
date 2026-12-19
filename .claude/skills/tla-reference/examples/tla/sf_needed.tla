---- MODULE sf_needed ----
EXTENDS Naturals
VARIABLES x, done
vars == <<x, done>>
Init == x = 0 /\ done = FALSE
Toggle == x' = 1 - x /\ UNCHANGED done
Finish == x = 0 /\ ~done /\ done' = TRUE /\ UNCHANGED x
Next == Toggle \/ Finish
Spec == Init /\ [][Next]_vars /\ WF_vars(Toggle) /\ WF_vars(Finish)
Done == <>done
====
