---------------------------- MODULE FunSetBroken ----------------------------
\* Hand-written judge for U6: USE's Set(K)->functions(Set(V)) is TLA+'s [S -> T].
\* Each ASSUME is one claim of spec-u6.md, numbered as there.
EXTENDS Integers, FiniteSets, TLC

S == {1, 2}
T == {"a", "b"}
Funs == [S -> T] \ {(1 :> "b" @@ 2 :> "b")}

ASSUME PrintT(Funs)
ASSUME Funs = { (1 :> "a" @@ 2 :> "a"), (1 :> "a" @@ 2 :> "b"),
                (1 :> "b" @@ 2 :> "a"), (1 :> "b" @@ 2 :> "b") }     \* claim 1
ASSUME Cardinality(Funs) = 4                                         \* claim 2
ASSUME (\E f \in Funs : f[1] # f[2]) = TRUE                          \* claim 3
ASSUME (\A f \in Funs : DOMAIN f = S) = TRUE                         \* claim 4
ASSUME (\E f \in Funs : f = (1 :> "a" @@ 2 :> "b")) = TRUE           \* claim 5
ASSUME (\E f \in Funs : f = (1 :> "a")) = FALSE                      \* claim 6
ASSUME (\A f \in Funs : f[1] = "a") = FALSE                          \* claim 7
ASSUME [{} -> {"a"}] = {<<>>}                                        \* claim 8
ASSUME [S -> {}] = {}                                                \* claim 9
ASSUME [{} -> {}] = {<<>>}                                           \* claim 10
ASSUME Cardinality([S -> 1..256]) = 65536                            \* claim 11
ASSUME (1 :> "a" @@ 2 :> "b") \in Funs                               \* claim 22
ASSUME (1 :> "a") \notin Funs                                        \* claim 24

\* A variable that ranges over the function set: TLC must reach exactly the 4 functions.
VARIABLE pc
Init == pc \in Funs
Next == pc' \in Funs
TypeOK == pc \in Funs /\ DOMAIN pc = S
=============================================================================
