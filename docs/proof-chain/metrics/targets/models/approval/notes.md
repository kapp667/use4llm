# What the approval model does not state directly

## Not stated

- **`RequestIsClosed`.** The USE grammar has no temporal operator.

## Stated indirectly

- **`DecisionsKept` and `ClosedStays`.** They are about every step, and USE has no constraint over a pair of states outside an operation. The model repeats both as postconditions of all five operations. An operation that somebody adds later escapes them until it has the same postconditions.
- **`DecisionsKept` compares objects.** A decision is an object, so the postcondition sees an added, removed, or moved decision. It does not see a changed answer inside an old decision. No operation changes one.
- **Fairness of `Decide` for each request.** `Request::beDecided` is the fair process, and it picks the employee and the answer. A request is passive in the requirements, but USE gives fairness only to a process of an object.
- **`Withdraw`.** The requirements name no actor. The process of the requester makes the call.
- **The sequence of creation.** The end `requests` of the association `Funding`, from the budget to the requests, is ordered.
- **`superiors`.** `closure` adds `null` for the employee who has no manager, and the operation removes it.
- **The next assignee.** `decide` relies on a fact of the table: only the director has no manager, and the director has authority over every request. No invariant states it.
- **The limit of two requests.** It is the constant `MaxRequests`. The employees, their limits, and their managers come from `start.cmd` only.
