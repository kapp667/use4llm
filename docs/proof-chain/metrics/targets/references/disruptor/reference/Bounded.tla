------------------------------ MODULE Bounded ------------------------------
(***************************************************************************)
(* MCDisruptor_SPMC with its bound written as a condition of EndWrite      *)
(* instead of a TLC state constraint.  The distinct states are the same.   *)
(* No step leaves the bound, so the action counts are those of the bounded *)
(* system, and TLC checks liveness on the whole graph.                     *)
(***************************************************************************)
EXTENDS MCDisruptor_SPMC

(* EndWrite, permitted only while the next event stays inside the bound. *)
Publish(w) == EndWrite(w) /\ published' < MaxPublished

BoundedNext ==
  \/ \E w \in Writers : BeginWrite(w)
  \/ \E w \in Writers : Publish(w)
  \/ \E r \in Readers : BeginRead(r)
  \/ \E r \in Readers : EndRead(r)

BoundedSpec == Init /\ [][BoundedNext]_vars /\ Fairness
=============================================================================
