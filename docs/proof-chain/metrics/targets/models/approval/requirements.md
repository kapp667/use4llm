# Approval of expense requests

Employees submit expense requests. A request goes to the manager of the requester. A manager without enough authority passes it on to the next manager. A manager can name a deputy. Nobody may decide on their own request.

## Entities, relations, and sizes

- **Employee**, 3 objects that exist from the start. An employee has a role, a limit, and at most one manager. An employee can have at most one deputy, who is another employee.

  | Employee | Role | Limit | Manager |
  | --- | --- | --- | --- |
  | Ann | clerk | 0 | Bob |
  | Bob | manager | 1 | Carol |
  | Carol | director | 2 | none |

- **Request**, created while the system runs, at most 2 in total. A request has a requester, an amount of 1 or 2, a category (hardware or travel), and a status: pending, approved, rejected, or withdrawn. It has an assignee, the employee who must decide on it. A request is never destroyed, and it keeps its last assignee when it closes.
- **Decision**, created while the system runs. A decision belongs to one request. It records who decided, the assignee on whose behalf the decision was made, and yes or no. The decisions of a request are ordered.
- **Budget**, 1 object. It has a fixed total of 3 and an amount spent.

An employee *has authority over* a request when the limit of the employee is at least the amount, and, if the category is travel, the role of the employee is director.

## What an observer sees

- Which requests exist, and the sequence of their creation. The first and the second request are different.
- For each request, its requester, amount, category, status, and assignee, and its decisions in order.
- The deputy of each employee.
- The amount spent.

## Initial state

There is one initial state. No request exists, nobody has a deputy, and nothing is spent.

## Operations

| Operation | Parameters | Permitted when | Effect |
| --- | --- | --- | --- |
| `Submit` | an employee, an amount of 1 or 2, and a category | Fewer than 2 requests exist. The employee has a manager. | A new pending request with these values. The assignee is the manager of the employee. |
| `Decide` | an employee, a request, and an answer, yes or no | The request is pending. The employee is the assignee or the present deputy of the assignee. The employee is not the requester. If the answer is yes and the assignee has authority over the request, the amount spent plus the amount of the request is at most 3. | A new decision at the end of the decisions of the request, with the employee, the assignee before the step, and the answer. The rest depends on the answer, as listed below. |
| `Withdraw` | a request | The request is pending. | The request is withdrawn. |
| `Delegate` | an employee and a deputy | The role of the employee is manager, so this is Bob. The employee has no deputy. The deputy is another employee. | The employee has this deputy. |
| `Revoke` | an employee | The role of the employee is manager. The employee has a deputy. | The employee has no deputy. |

The further effect of `Decide`:

- If the answer is no, the request is rejected.
- If the answer is yes and the assignee has authority over the request, the request is approved, and the amount spent goes up by its amount.
- If the answer is yes and the assignee has no authority over it, the request stays pending, and the manager of the assignee becomes the new assignee.

The authority of the assignee counts, not the authority of a deputy who decides for the assignee.

## Concurrency and fairness

The operations on the two requests and on the deputies interleave in every order.

A fairness assumption concerns only calls that change the state. Weak fairness of an operation says: if the operation stays permitted forever from some moment on, it happens again and again. Strong fairness says: if the operation is permitted again and again, even with interruptions, it happens again and again.

- Weak fairness, for each request, of `Decide` on that request, by any employee and with any answer.

## Steps, states, and counts

- One call of one operation is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- An operation is permitted when all its conditions hold. A permitted call that changes nothing is still a step.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps or a log.
- The count of an operation is a sum over all reachable states. Each state adds the number of permitted choices of the operation's parameters, times the number of results when the effect leaves a choice open.
- A state is blocked when no operation is permitted in it. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

In every state:

- `NoDeadlock`. No reachable state is blocked. When all requests are closed, Bob can still name and revoke a deputy.
- `NoSelfDecision`. No decision on a request was made by its requester.
- `ApprovedWithAuthority`. Every approved request has a decision with the answer yes that was made on behalf of an employee with authority over the request.
- `RejectedOnce`. A rejected request has exactly one decision with the answer no. Every other request has none.
- `DecidedAbove`. Every decision on a request was made on behalf of a manager of the requester, direct or indirect.
- `EachDecidesOnce`. No two decisions on the same request were made on behalf of the same employee.
- `BudgetRespected`. The amount spent is at most 3, and it equals the sum of the amounts of the approved requests.

For every step, with the values before and after it:

- `DecisionsKept`. If the decisions of a request change, the request was pending before the step, and the new list is the old list with one decision added at the end.
- `ClosedStays`. If a request is approved, rejected, or withdrawn before the step, none of its facts changes, except that this property does not speak about its decisions.

Over time, with the fairness above:

- `RequestIsClosed`. Whenever a request is pending, it is later no longer pending.

Without the fairness assumption, `RequestIsClosed` is violated.

## Faulty version

`Decide` no longer checks that the employee is not the requester. When Bob names Ann as deputy, Ann can decide on her own request. `NoSelfDecision` is violated. All other properties still hold.
