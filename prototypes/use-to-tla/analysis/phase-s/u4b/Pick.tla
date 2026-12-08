---- MODULE Pick ----
\* The hand-written judge of unit U4b: the worker of pick.use in plain TLA+. Each step adds one
\* element of 1..3 to s, then stores in n the element CHOOSE picks among those above 1, or Undef
\* when there is none, and in ok whether that element is above 1. The ASSUMEs state what U4b
\* claims of CHOOSE: on a match it picks an element that satisfies the predicate, and on no match
\* the guard gives Undef.
EXTENDS Integers, FiniteSets, TLC

CONSTANT Undef
VARIABLES s, ok, n, pc
vars == <<s, ok, n, pc>>

AnyGt1(S) == IF \E x \in S : x > 1 THEN CHOOSE x \in S : x > 1 ELSE Undef
Gt(a, b) == IF a = Undef THEN Undef ELSE a > b

ASSUME \A S \in SUBSET (1..3) : (\E x \in S : x > 1) => AnyGt1(S) \in S /\ AnyGt1(S) > 1
ASSUME \A S \in SUBSET (1..3) : ~(\E x \in S : x > 1) => AnyGt1(S) = Undef

Next1(from, to) ==
  /\ pc = from
  /\ \E v \in (1..3) \ s :
       /\ s' = s \cup {v}
       /\ n' = AnyGt1(s')
       /\ ok' = Gt(AnyGt1(s'), 1)
  /\ pc' = to

Init == s = {} /\ ok = Undef /\ n = Undef /\ pc = "A"
Next == Next1("A", "B") \/ Next1("B", "C") \/ Next1("C", "Done")
Spec == Init /\ [][Next]_vars

Picked == (\E x \in s : x > 1) => AnyGt1(s) > 1
OkDefined == (ok = Undef) = ~(\E x \in s : x > 1)
====
