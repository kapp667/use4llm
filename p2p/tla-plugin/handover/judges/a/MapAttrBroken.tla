---------------------------- MODULE MapAttrBroken ----------------------------
(* Hand-written judge for the USE type Map(K, V). A USE map is a TLA+ function:
   Map{k1 |-> v1, ..., kn |-> vn}  is  Put(...Put(k1 :> v1, k2, v2)..., kn, vn)
   m->put(k, v)                    is  (k :> v) @@ m
   m->get(k)                       is  m[k], only for k \in DOMAIN m
   m->keys()                       is  DOMAIN m                                  *)
EXTENDS TLC, Integers

Put(f, k, v) == k :> v   \* broken: drops the old keys

\* Claims 1 to 10 of the spec, as TLC evaluates them.
\* EXCEPT agrees with put on a key in the domain, and does not add a key outside it.
\* The SOIL trace of claim 12: pc := Map{1 |-> 'a'}; step(2, 'b'); step(1, 'z').

Keys == {1, 2}
Vals == {"a", "b", "z"}
VARIABLE pc
Init == pc = (1 :> "a")
Next == \E k \in Keys, v \in Vals : pc' = Put(pc, k, v)          \* Sys::step(k, v)
TypeOK == /\ DOMAIN pc \subseteq Keys /\ 1 \in DOMAIN pc
          /\ \A k \in DOMAIN pc : pc[k] \in Vals
PutIsExcept == \A k \in DOMAIN pc, v \in Vals : Put(pc, k, v) = [pc EXCEPT ![k] = v]
=============================================================================
