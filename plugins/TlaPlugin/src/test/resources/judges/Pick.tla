---- MODULE Pick ----
\* The hand-written judge of unit U4b: the worker of pick.use in plain TLA+. Each step adds one
\* element of 1..3 to s, then stores in n the unique element of s above 2, or Undef when there is
\* none, and in ok whether that element is above 2. The judge does not copy the generated spec's rule:
\* it names the match by its uniqueness, so a state with several matches would make TLC fail.
EXTENDS Integers, FiniteSets, TLC

CONSTANT Undef
VARIABLES s, ok, n, pc
vars == <<s, ok, n, pc>>

AnyGt2(S) == IF \E x \in S : x > 2 THEN CHOOSE x \in S : x > 2 /\ \A y \in S : y > 2 => y = x ELSE Undef
Gt(a, b) == IF a = Undef THEN Undef ELSE a > b

Next1(from, to) ==
  /\ pc = from
  /\ \E v \in (1..3) \ s :
       /\ s' = s \cup {v}
       /\ n' = AnyGt2(s')
       /\ ok' = Gt(AnyGt2(s'), 2)
  /\ pc' = to

Init == s = {} /\ ok = Undef /\ n = Undef /\ pc = "A"
Terminating == /\ pc = "Done" /\ UNCHANGED vars
Next == Next1("A", "B") \/ Next1("B", "C") \/ Next1("C", "Done") \/ Terminating
Spec == Init /\ [][Next]_vars

Picked == (3 \in s) => n = 3 /\ ok = TRUE
OkDefined == (ok = Undef) = ~(\E x \in s : x > 2)
====
