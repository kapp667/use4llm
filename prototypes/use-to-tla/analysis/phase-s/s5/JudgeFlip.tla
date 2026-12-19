---- MODULE JudgeFlip ----
\* Hand-written judge of unit S5 for flip.use: a Boolean b, two weakly fair actions, flip that
\* changes b and noop that does not. The angle form <<A>>_b needs A to change b.
VARIABLE b
Init == b = FALSE
flip == b' = ~b
noop == b' = b
Next == flip \/ noop
Spec == Init /\ [][Next]_b /\ WF_b(flip) /\ WF_b(noop)
PropFlip == []<><<flip>>_b
PropNoop == []<><<noop>>_b
====
