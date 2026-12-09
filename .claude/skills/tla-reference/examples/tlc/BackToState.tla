---- MODULE BackToState ----
\* x cycles 0, 1, 0 under weak fairness and never reaches 2. TLC prints a lasso that ends
\* "Back to state 1".
EXTENDS Naturals
VARIABLE x
Init == x = 0
Next == x' = 1 - x
Spec == Init /\ [][Next]_x /\ WF_x(Next)
Reach2 == <>(x = 2)
====
