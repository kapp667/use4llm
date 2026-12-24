# Two-phase commit

A transaction manager decides whether a transaction that spans several resource managers commits or aborts. It commits only after every resource manager has announced that it is prepared. All resource managers must reach the same outcome.

## Entities, relations, and sizes

All objects exist from the start. No object is created or destroyed.

- **Resource manager**, 3 objects. Its status is working, prepared, committed, or aborted.
- **Transaction manager**, 1 object, related to all the resource managers. Its status is init, committed, or aborted. It also keeps the set of resource managers whose announcement it has recorded.

## What an observer sees

- The status of each resource manager.
- For each resource manager, whether it has ever announced that it is prepared. An announcement is never withdrawn. A resource manager that aborted by its own choice from working has not announced. One that aborted because of the transaction manager may have announced. These are different states.
- The status of the transaction manager, and the set of resource managers that it has recorded.
- Whether the transaction manager has announced "commit" or "abort". This always agrees with its status, so it adds no states.

## Initial state

There is one initial state. Every resource manager is working. The transaction manager is at init and has recorded nobody. Nothing has been announced.

## Operations

| Operation | Parameters | Permitted when | Effect |
| --- | --- | --- | --- |
| `RMPrepare` | a resource manager | It is working. | It becomes prepared and announces it. |
| `RMChooseToAbort` | a resource manager | It is working. | It becomes aborted. It announces nothing. |
| `RMRcvCommitMsg` | a resource manager | The transaction manager has announced "commit". The status of the resource manager does not matter. | It becomes committed. If it already is, the call changes nothing. |
| `RMRcvAbortMsg` | a resource manager | The transaction manager has announced "abort". The status of the resource manager does not matter. | It becomes aborted. If it already is, the call changes nothing. |
| `TMRcvPrepared` | a resource manager | The transaction manager is at init. The resource manager has announced that it is prepared. | The transaction manager records it. If it is already recorded, the call changes nothing. |
| `TMCommit` | none | The transaction manager is at init. It has recorded every resource manager. | The transaction manager becomes committed and announces "commit". |
| `TMAbort` | none | The transaction manager is at init. | The transaction manager becomes aborted and announces "abort". |

## Concurrency

Each resource manager and the transaction manager act on their own, and their steps interleave in every order. The transaction manager waits for the announcements, and a prepared resource manager waits for the outcome. There is no fairness assumption, so any actor can stop at any moment.

## Steps, states, and counts

- One call of one operation is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- An operation is permitted when all its conditions hold. A permitted call that changes nothing is still a step.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps or a log.
- The count of an operation is a sum over all reachable states. Each state adds the number of permitted choices of the operation's parameters, times the number of results when the effect leaves a choice open.
- A state is blocked when no operation is permitted in it. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

- `NoDeadlock`. No reachable state is blocked. After the outcome is announced, each resource manager can receive it again and again, so the end of the transaction is not a blocked state.
- `TPTypeOK`. Every fact has one of the values listed above.
- `Consistent`. In every state, no resource manager is aborted while another one is committed.
- `FollowsCommitRule`. All resource managers start in working, and each step changes the status of no resource manager or of exactly one. The permitted changes are:
  - from working to prepared,
  - from prepared to committed, when every resource manager is prepared or committed before the step,
  - from working or prepared to aborted, when no resource manager is committed before the step.

## Faulty version

The operation `TMAbort` does not exist. The transaction manager waits for all the announcements and never gives up. When a resource manager aborts by its own choice, the others can wait forever. `NoDeadlock` is violated: the state where all three have aborted by their own choice is blocked. `TPTypeOK`, `Consistent`, and `FollowsCommitRule` still hold.
