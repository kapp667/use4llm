---------------------------- MODULE MapAttr ----------------------------
(* Hand-written judge for the USE type Map(K, V). A USE map is a TLA+ function:
   Map{k1 |-> v1, ..., kn |-> vn}  is  Put(...Put(k1 :> v1, k2, v2)..., kn, vn)
   m->put(k, v)                    is  (k :> v) @@ m
   m->get(k)                       is  m[k], only for k \in DOMAIN m
   m->keys()                       is  DOMAIN m                                  *)
EXTENDS TLC, Integers

Put(f, k, v) == (k :> v) @@ f

\* Claims 1 to 10 of the spec, as TLC evaluates them.
ASSUME (2 :> "b") @@ (1 :> "a") = Put(1 :> "a", 2, "b")            \* key order does not matter
ASSUME Put(1 :> "a", 2, "b") = [k \in {1, 2} |-> IF k = 1 THEN "a" ELSE "b"]
ASSUME Put(1 :> "a", 1, "z") = (1 :> "z")                         \* put replaces
ASSUME (1 :> "a")[1] = "a"                                         \* get
ASSUME DOMAIN Put(1 :> "a", 2, "b") = {1, 2}                       \* keys
ASSUME Put(1 :> "a", 1, "b") = (1 :> "b")                          \* a repeated literal key keeps its last value
ASSUME (1 :> "a") # (1 :> "b")
\* EXCEPT agrees with put on a key in the domain, and does not add a key outside it.
ASSUME [(1 :> "a") EXCEPT ![1] = "z"] = Put(1 :> "a", 1, "z")
ASSUME [(1 :> "a") EXCEPT ![2] = "b"] = (1 :> "a")
\* The SOIL trace of claim 12: pc := Map{1 |-> 'a'}; step(2, 'b'); step(1, 'z').
ASSUME Put(Put(1 :> "a", 2, "b"), 1, "z") = (1 :> "z") @@ (2 :> "b")

Keys == {1, 2}
Vals == {"a", "b", "z"}
VARIABLE pc
Init == pc = (1 :> "a")
Next == \E k \in Keys, v \in Vals : pc' = Put(pc, k, v)          \* Sys::step(k, v)
TypeOK == /\ DOMAIN pc \subseteq Keys /\ 1 \in DOMAIN pc
          /\ \A k \in DOMAIN pc : pc[k] \in Vals
PutIsExcept == \A k \in DOMAIN pc, v \in Vals : Put(pc, k, v) = [pc EXCEPT ![k] = v]
=============================================================================
