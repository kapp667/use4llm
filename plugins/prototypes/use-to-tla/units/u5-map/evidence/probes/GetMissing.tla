---------------------------- MODULE GetMissing ----------------------------
(* f[x] outside DOMAIN f: TLC stops with an error. USE's m->get(x) is undefined there. *)
EXTENDS TLC
ASSUME PrintT((1 :> "a")[3])
=============================================================================
