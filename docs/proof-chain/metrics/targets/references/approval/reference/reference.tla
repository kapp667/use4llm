---- MODULE reference ----
\* Independent reference for ../../../models/approval/requirements.md.
EXTENDS Integers, Sequences, FiniteSets

Employees == {"ann", "bob", "carol"}
Role      == [ann |-> "clerk", bob |-> "manager", carol |-> "director"]
Limit     == [ann |-> 0, bob |-> 1, carol |-> 2]
Manager   == [ann |-> "bob", bob |-> "carol", carol |-> "none"]
Delegators == {e \in Employees : Role[e] = "manager"}
Requests  == 1..2
Amounts   == 1..2
Categories == {"hardware", "travel"}
Budget    == 3

VARIABLES req, decisions, deputy, spent
vars == <<req, decisions, deputy, spent>>
NoRequest == [status |-> "none", requester |-> "none", amount |-> 0,
              category |-> "none", assignee |-> "none"]

RECURSIVE Sum(_, _), Above(_)
Sum(f, S) == IF S = {} THEN 0
             ELSE LET e == CHOOSE e \in S : TRUE IN f[e] + Sum(f, S \ {e})
Above(e) == IF Manager[e] = "none" THEN {} ELSE {Manager[e]} \cup Above(Manager[e])

HasAuthority(e, r) ==
  /\ Limit[e] >= req[r].amount
  /\ req[r].category = "travel" => Role[e] = "director"
Pending(r) == req[r].status = "pending"

Init ==
  /\ req = [r \in Requests |-> NoRequest]
  /\ decisions = [r \in Requests |-> <<>>]
  /\ deputy = [e \in Employees |-> "none"]
  /\ spent = 0

Submit(e, r, a, k) ==
  /\ req[r].status = "none" /\ \A n \in Requests : n < r => req[n].status # "none"
  /\ Manager[e] # "none"
  /\ req' = [req EXCEPT ![r] = [status |-> "pending", requester |-> e, amount |-> a,
                                category |-> k, assignee |-> Manager[e]]]
  /\ UNCHANGED <<decisions, deputy, spent>>

MayDecide(e, r) ==
  /\ Pending(r)
  /\ e = req[r].assignee \/ e = deputy[req[r].assignee]
  /\ e # req[r].requester

\* The three outcomes of one decision: approve, pass on to the next manager, reject.
Decide(e, r, accept) ==
  LET a == req[r].assignee IN
  /\ MayDecide(e, r)
  /\ (accept /\ HasAuthority(a, r)) => spent + req[r].amount <= Budget
  /\ decisions' = [decisions EXCEPT ![r] = Append(@, [by |-> e, for |-> a, accept |-> accept])]
  /\ req' = IF ~accept THEN [req EXCEPT ![r].status = "rejected"]
            ELSE IF HasAuthority(a, r) THEN [req EXCEPT ![r].status = "approved"]
            ELSE [req EXCEPT ![r].assignee = Manager[a]]
  /\ spent' = IF accept /\ HasAuthority(a, r) THEN spent + req[r].amount ELSE spent
  /\ UNCHANGED deputy

Withdraw(r) ==
  /\ Pending(r)
  /\ req' = [req EXCEPT ![r].status = "withdrawn"]
  /\ UNCHANGED <<decisions, deputy, spent>>

Delegate(m, d) ==
  /\ deputy[m] = "none" /\ d # m
  /\ deputy' = [deputy EXCEPT ![m] = d]
  /\ UNCHANGED <<req, decisions, spent>>

Revoke(m) ==
  /\ deputy[m] # "none"
  /\ deputy' = [deputy EXCEPT ![m] = "none"]
  /\ UNCHANGED <<req, decisions, spent>>

Next ==
  \/ \E e \in Employees, r \in Requests, a \in Amounts, k \in Categories : Submit(e, r, a, k)
  \/ \E e \in Employees, r \in Requests, accept \in BOOLEAN : Decide(e, r, accept)
  \/ \E r \in Requests : Withdraw(r)
  \/ \E m \in Delegators, d \in Employees : Delegate(m, d)
  \/ \E m \in Delegators : Revoke(m)

Decided(r) == \E e \in Employees, accept \in BOOLEAN : Decide(e, r, accept)
Unfair == Init /\ [][Next]_vars
Spec == Unfair /\ \A r \in Requests : WF_vars(Decided(r))

Steps(r) == {decisions[r][i] : i \in DOMAIN decisions[r]}
NoSelfDecision == \A r \in Requests : \A d \in Steps(r) : d.by # req[r].requester
ApprovedWithAuthority ==
  \A r \in Requests : req[r].status = "approved" =>
    \E d \in Steps(r) : d.accept /\ HasAuthority(d.for, r)
RejectedOnce ==
  \A r \in Requests :
    Cardinality({i \in DOMAIN decisions[r] : ~decisions[r][i].accept})
      = IF req[r].status = "rejected" THEN 1 ELSE 0
DecidedAbove == \A r \in Requests : \A d \in Steps(r) : d.for \in Above(req[r].requester)
EachDecidesOnce ==
  \A r \in Requests : \A i, j \in DOMAIN decisions[r] :
    i # j => decisions[r][i].for # decisions[r][j].for
BudgetRespected ==
  /\ spent <= Budget
  /\ spent = Sum([r \in Requests |-> IF req[r].status = "approved" THEN req[r].amount ELSE 0],
                 Requests)
DecisionsKept ==
  [][\A r \in Requests : decisions'[r] # decisions[r] =>
        /\ Pending(r)
        /\ Len(decisions'[r]) = Len(decisions[r]) + 1
        /\ SubSeq(decisions'[r], 1, Len(decisions[r])) = decisions[r]]_vars
ClosedStays ==
  [][\A r \in Requests : req[r].status \in {"approved", "rejected", "withdrawn"}
        => req'[r] = req[r]]_vars
RequestIsClosed == \A r \in Requests : Pending(r) ~> ~Pending(r)
====
