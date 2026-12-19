---- MODULE UseOps ----
EXTENDS Integers, FiniteSets, Sequences, TLC
\* Fixed prelude of every translated USE model: OCL's undefined value and USE's semantics
\* of the operations that need more than one TLA+ operator.
CONSTANT Undef
Show(v) == IF v = Undef THEN "undefined" ELSE IF v = TRUE THEN "true" ELSE "false"
\* USE's three-valued Boolean operations (StandardOperationsBoolean).
BNot(a) == IF a = Undef THEN Undef ELSE ~a
BAnd(a, b) == IF a = FALSE \/ b = FALSE THEN FALSE ELSE IF a = Undef \/ b = Undef THEN Undef ELSE TRUE
BOr(a, b) == IF a = TRUE \/ b = TRUE THEN TRUE ELSE IF a = Undef \/ b = Undef THEN Undef ELSE FALSE
BImp(a, b) == IF a = FALSE \/ b = TRUE THEN TRUE ELSE IF a = Undef \/ b = Undef THEN Undef ELSE FALSE
BXor(a, b) == IF a = Undef \/ b = Undef THEN Undef ELSE a # b
\* Java's int division and remainder, which truncate toward zero (TLA+ \div and % floor).
IAbs(a) == IF a < 0 THEN -a ELSE a
JDiv(a, b) == IF (a >= 0) = (b > 0) THEN IAbs(a) \div IAbs(b) ELSE -(IAbs(a) \div IAbs(b))
JMod(a, b) == a - b * JDiv(a, b)
\* Collections: a Set is a set, a Sequence or OrderedSet a tuple, a Bag a function from its
\* elements to their positive counts.
SeqElems(q) == {q[i] : i \in 1..Len(q)}
RECURSIVE SumF(_, _)
SumF(S, f) == IF S = {} THEN 0 ELSE LET x == CHOOSE y \in S : TRUE IN f[x] + SumF(S \ {x}, f)
EmptyBag == [x \in {} |-> 0]
BagCount(b, x) == IF x \in DOMAIN b THEN b[x] ELSE 0
\* TLCEval materializes a function, which TLC otherwise re-evaluates at each application.
BagPlus(a, b) == TLCEval([e \in DOMAIN a \cup DOMAIN b |-> BagCount(a, e) + BagCount(b, e)])
SetToBag(S) == [x \in S |-> 1]
SeqToBag(q) == [x \in SeqElems(q) |-> Cardinality({i \in 1..Len(q) : q[i] = x})]
\* The sum of the bags G[x], each counted W[x] times, for x in S.
RECURSIVE BagSumW(_, _, _)
BagSumW(S, G, W) == IF S = {} THEN EmptyBag
                    ELSE LET x == CHOOSE y \in S : TRUE
                         IN BagPlus([e \in DOMAIN G[x] |-> G[x][e] * W[x]], BagSumW(S \ {x}, G, W))

\* Fail: the call is rolled back (a failed precondition, or a statement USE refuses).
\* Unset: the result variable before the body assigns it.
CONSTANTS Fail, Unset
\* The object pools, one per class (settings: objects).
CONSTANTS O_BirthCall1, O_BirthCall2, O_Person1, O_Person2
Pool_BirthCall == {O_BirthCall1, O_BirthCall2}
Pool_Person == {O_Person1, O_Person2}
AllObjs == Pool_BirthCall \cup Pool_Person
ClassOf == [o \in Pool_BirthCall |-> "BirthCall"] @@ [o \in Pool_Person |-> "Person"]

InitState == [objs |-> {}, cls |-> ClassOf, att |-> ("BirthCall::aName" :> [o \in {O_BirthCall1, O_BirthCall2} |-> Undef] @@ "Person::name" :> [o \in {O_Person1, O_Person2} |-> Undef]), lnk |-> [x \in {} |-> {}]]

\* new BirthCall
New_BirthCall(s, p) ==
  LET s0 == [s EXCEPT !.objs = @ \cup {p}] IN
  s0

\* new Person
New_Person(s, p) ==
  LET s0 == [s EXCEPT !.objs = @ \cup {p}] IN
  s0

\* BirthCall::birth
PreC_BirthCall_birth_nameFree(s, self, a_n) == ((LET r_1 == {o_2 \in s.objs : s.cls[o_2] \in {"Person"}} IN IF r_1 = Undef THEN Undef ELSE \A v_3 \in r_1 : (BOr(((LET o_4 == v_3 IN IF o_4 = Undef THEN Undef ELSE s.att["Person::name"][o_4]) = Undef), ((LET o_5 == v_3 IN IF o_5 = Undef THEN Undef ELSE s.att["Person::name"][o_5]) # a_n))) = TRUE)) = TRUE
Pre_BirthCall_birth(s, self, a_n) ==
  /\ PreC_BirthCall_birth_nameFree(s, self, a_n)
Body_BirthCall_birth(s, self, a_n) ==
  LET c0 == [s |-> s, v_self |-> self, v_n |-> a_n, v_p |-> Undef] IN
  LET c_6 == [c0 EXCEPT !.v_p = Undef] IN
  LET c_7 ==
      LET o_8 == c_6.v_self IN IF o_8 = Undef THEN Fail ELSE [c_6 EXCEPT !.s.att["BirthCall::aName"][o_8] = c_6.v_n]
  IN IF c_7 = Fail THEN Fail ELSE
  LET c_9 ==
      IF Pool_Person \ c_7.s.objs = {} THEN Fail ELSE
      LET f_10 == CHOOSE x \in Pool_Person \ c_7.s.objs : TRUE IN
      [c_7 EXCEPT !.s = New_Person(c_7.s, f_10), !.v_p = f_10]
  IN IF c_9 = Fail THEN Fail ELSE
  LET o_11 == c_9.v_p IN IF o_11 = Undef THEN Fail ELSE [c_9 EXCEPT !.s.att["Person::name"][o_11] = c_9.v_n]
Run_BirthCall_birth(s, self, a_n) == IF Pre_BirthCall_birth(s, self, a_n) THEN (LET r == Body_BirthCall_birth(s, self, a_n) IN r) ELSE Fail

VARIABLES st, last
vars == <<st, last>>

Init == st = InitState /\ last = [step |-> "none", op |-> "none"]

\* step new BirthCall call birth: the call on self in state s, the operation its class resolves
Call_new_call_BirthCall_birth(s, self, a_n) == CASE s.cls[self] \in {"BirthCall"} -> [op |-> "BirthCall::birth", r |-> Run_BirthCall_birth(s, self, a_n)]
Step_new_call_BirthCall_birth(p, a_n) ==
  LET s1 == New_BirthCall(st, p) IN
  LET x == Call_new_call_BirthCall_birth(s1, p, a_n) IN
  /\ x.r # Fail
  /\ st' = x.r.s
  /\ last' = [step |-> "new+call", op |-> x.op, self |-> p, args |-> <<a_n>>, pre |-> s1]

Next ==
  \/ \E p \in Pool_BirthCall \ st.objs : LET s1 == New_BirthCall(st, p) IN \E a_n \in {"Ada", "Bob"} : Step_new_call_BirthCall_birth(p, a_n)

Spec == Init /\ [][Next]_vars

\* Person::nameIsUnique
Inv_Person_nameIsUnique_value(s) == (LET r_12 == {o_13 \in s.objs : s.cls[o_13] \in {"Person"}} IN IF r_12 = Undef THEN Undef ELSE \A v_14 \in r_12 : ((LET r_15 == {o_16 \in s.objs : s.cls[o_16] \in {"Person"}} IN IF r_15 = Undef THEN Undef ELSE \A v_17 \in r_15 : (BImp(BAnd((v_14 # v_17), ((LET o_18 == v_14 IN IF o_18 = Undef THEN Undef ELSE s.att["Person::name"][o_18]) # Undef)), ((LET o_19 == v_14 IN IF o_19 = Undef THEN Undef ELSE s.att["Person::name"][o_19]) # (LET o_20 == v_17 IN IF o_20 = Undef THEN Undef ELSE s.att["Person::name"][o_20])))) = TRUE)) = TRUE)
Inv_Person_nameIsUnique == Inv_Person_nameIsUnique_value(st) = TRUE

====
