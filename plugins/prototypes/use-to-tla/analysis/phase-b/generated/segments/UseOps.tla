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

InitState == [objs |-> {}, cls |-> ClassOf, att |-> ("BirthCall::aName" :> [o \in {O_BirthCall1, O_BirthCall2} |-> Undef] @@ "BirthCall::free" :> [o \in {O_BirthCall1, O_BirthCall2} |-> Undef] @@ "BirthCall::pc" :> [o \in {O_BirthCall1, O_BirthCall2} |-> Undef] @@ "Person::name" :> [o \in {O_Person1, O_Person2} |-> Undef]), lnk |-> [x \in {} |-> {}]]

\* new BirthCall
New_BirthCall(s, p) ==
  LET s0 == [s EXCEPT !.objs = @ \cup {p}] IN
  s0

\* new Person
New_Person(s, p) ==
  LET s0 == [s EXCEPT !.objs = @ \cup {p}] IN
  s0

\* BirthCall::birthCheck
PreC_BirthCall_birthCheck_fresh(s, self, a_n) == (((LET o_1 == self IN IF o_1 = Undef THEN Undef ELSE s.att["BirthCall::pc"][o_1]) = Undef)) = TRUE
Pre_BirthCall_birthCheck(s, self, a_n) ==
  /\ PreC_BirthCall_birthCheck_fresh(s, self, a_n)
Body_BirthCall_birthCheck(s, self, a_n) ==
  LET c0 == [s |-> s, v_self |-> self, v_n |-> a_n] IN
  LET c_2 ==
      LET o_3 == c0.v_self IN IF o_3 = Undef THEN Fail ELSE [c0 EXCEPT !.s.att["BirthCall::aName"][o_3] = c0.v_n]
  IN IF c_2 = Fail THEN Fail ELSE
  LET c_4 ==
      LET o_5 == c_2.v_self IN IF o_5 = Undef THEN Fail ELSE [c_2 EXCEPT !.s.att["BirthCall::free"][o_5] = (LET r_6 == {o_7 \in c_2.s.objs : c_2.s.cls[o_7] \in {"Person"}} IN IF r_6 = Undef THEN Undef ELSE \A v_8 \in r_6 : (BOr(((LET o_9 == v_8 IN IF o_9 = Undef THEN Undef ELSE c_2.s.att["Person::name"][o_9]) = Undef), ((LET o_10 == v_8 IN IF o_10 = Undef THEN Undef ELSE c_2.s.att["Person::name"][o_10]) # c_2.v_n))) = TRUE)]
  IN IF c_4 = Fail THEN Fail ELSE
  LET o_11 == c_4.v_self IN IF o_11 = Undef THEN Fail ELSE [c_4 EXCEPT !.s.att["BirthCall::pc"][o_11] = "write"]
Run_BirthCall_birthCheck(s, self, a_n) == IF Pre_BirthCall_birthCheck(s, self, a_n) THEN (LET r == Body_BirthCall_birthCheck(s, self, a_n) IN r) ELSE Fail

\* BirthCall::birthWrite
PreC_BirthCall_birthWrite_atWrite(s, self) == (((LET o_12 == self IN IF o_12 = Undef THEN Undef ELSE s.att["BirthCall::pc"][o_12]) = "write")) = TRUE
Pre_BirthCall_birthWrite(s, self) ==
  /\ PreC_BirthCall_birthWrite_atWrite(s, self)
Body_BirthCall_birthWrite(s, self) ==
  LET c0 == [s |-> s, v_self |-> self, v_p |-> Undef] IN
  LET c_13 == [c0 EXCEPT !.v_p = Undef] IN
  LET c_14 ==
      LET b_15 == (LET o_16 == c_13.v_self IN IF o_16 = Undef THEN Undef ELSE c_13.s.att["BirthCall::free"][o_16]) IN
      IF b_15 = TRUE THEN
        LET c_17 ==
            IF Pool_Person \ c_13.s.objs = {} THEN Fail ELSE
            LET f_18 == CHOOSE x \in Pool_Person \ c_13.s.objs : TRUE IN
            [c_13 EXCEPT !.s = New_Person(c_13.s, f_18), !.v_p = f_18]
        IN IF c_17 = Fail THEN Fail ELSE
        LET o_19 == c_17.v_p IN IF o_19 = Undef THEN Fail ELSE [c_17 EXCEPT !.s.att["Person::name"][o_19] = (LET o_20 == c_17.v_self IN IF o_20 = Undef THEN Undef ELSE c_17.s.att["BirthCall::aName"][o_20])]
      ELSE
        c_13
  IN IF c_14 = Fail THEN Fail ELSE
  LET o_21 == c_14.v_self IN IF o_21 = Undef THEN Fail ELSE [c_14 EXCEPT !.s.att["BirthCall::pc"][o_21] = "done"]
Run_BirthCall_birthWrite(s, self) == IF Pre_BirthCall_birthWrite(s, self) THEN (LET r == Body_BirthCall_birthWrite(s, self) IN r) ELSE Fail

VARIABLES st, last
vars == <<st, last>>

Init == st = InitState /\ last = [step |-> "none", op |-> "none"]

\* step new BirthCall call birthCheck: the call on self in state s, the operation its class resolves
Call_new_call_BirthCall_birthCheck(s, self, a_n) == CASE s.cls[self] \in {"BirthCall"} -> [op |-> "BirthCall::birthCheck", r |-> Run_BirthCall_birthCheck(s, self, a_n)]
Step_new_call_BirthCall_birthCheck(p, a_n) ==
  LET s1 == New_BirthCall(st, p) IN
  LET x == Call_new_call_BirthCall_birthCheck(s1, p, a_n) IN
  /\ x.r # Fail
  /\ st' = x.r.s
  /\ last' = [step |-> "new+call", op |-> x.op, self |-> p, args |-> <<a_n>>, pre |-> s1]

\* step call BirthCall::birthWrite: the call on self in state s, the operation its class resolves
Call_call_BirthCall_birthWrite(s, self) == CASE s.cls[self] \in {"BirthCall"} -> [op |-> "BirthCall::birthWrite", r |-> Run_BirthCall_birthWrite(s, self)]
Step_call_BirthCall_birthWrite(self) ==
  LET x == Call_call_BirthCall_birthWrite(st, self) IN
  /\ x.r # Fail
  /\ st' = x.r.s
  /\ last' = [step |-> "call", op |-> x.op, self |-> self, args |-> <<>>, pre |-> st]

Next ==
  \/ \E p \in Pool_BirthCall \ st.objs : LET s1 == New_BirthCall(st, p) IN \E a_n \in {"Ada", "Bob"} : Step_new_call_BirthCall_birthCheck(p, a_n)
  \/ \E self \in {o \in st.objs : st.cls[o] \in {"BirthCall"}} : Step_call_BirthCall_birthWrite(self)

Spec == Init /\ [][Next]_vars

\* Person::nameIsUnique
Inv_Person_nameIsUnique_value(s) == (LET r_22 == {o_23 \in s.objs : s.cls[o_23] \in {"Person"}} IN IF r_22 = Undef THEN Undef ELSE \A v_24 \in r_22 : ((LET r_25 == {o_26 \in s.objs : s.cls[o_26] \in {"Person"}} IN IF r_25 = Undef THEN Undef ELSE \A v_27 \in r_25 : (BImp(BAnd((v_24 # v_27), ((LET o_28 == v_24 IN IF o_28 = Undef THEN Undef ELSE s.att["Person::name"][o_28]) # Undef)), ((LET o_29 == v_24 IN IF o_29 = Undef THEN Undef ELSE s.att["Person::name"][o_29]) # (LET o_30 == v_27 IN IF o_30 = Undef THEN Undef ELSE s.att["Person::name"][o_30])))) = TRUE)) = TRUE)
Inv_Person_nameIsUnique == Inv_Person_nameIsUnique_value(st) = TRUE

====
