# Scheduling allocator

An allocator shares resources among clients. A client asks for a set of resources and waits until it has them all. The allocator can grant a request in parts. It keeps a waiting list, so that no client waits forever.

## Entities, relations, and sizes

All objects exist from the start. No object is created or destroyed.

- **Client**, 3 objects.
- **Resource**, 2 objects.
- **Allocator**, 1 object. It has a waiting list, which is an ordered list of clients.
- A client *still wants* a set of resources. This set is the part of its request that is not yet granted.
- A client *holds* a set of resources.

A resource is free when no client holds it.

## What an observer sees

- For each client, the set of resources that it still wants.
- For each client, the set of resources that it holds.
- The waiting list, with its order.

## Initial state

There is one initial state. No client wants or holds anything, and the waiting list is empty.

## Operations

| Operation | Parameters | Permitted when | Effect |
| --- | --- | --- | --- |
| `Request` | a client and a set of resources | The set is not empty. The client wants nothing and holds nothing. | The client now wants the set. The waiting list does not change. |
| `Schedule` | none | At least one client wants something and is not on the waiting list. | All such clients join the end of the waiting list, in one step. Their order among themselves is free. Each possible order is a separate result. |
| `Allocate` | a client and a set of resources | The set is not empty. Every resource in it is free and wanted by the client. The client is on the waiting list. No client that is earlier on the list wants any resource of the set. | The client holds the set in addition to what it held. It no longer wants the set. If it now wants nothing, it leaves the waiting list. The other clients keep their order. |
| `Return` | a client and a set of resources | The set is not empty. The client holds every resource in it. | The client no longer holds the set. A client can return resources before its request is complete. The client does not want them again. |

With 2 resources, a set parameter has 3 possible values that are not empty.

## Concurrency and fairness

Each client and the allocator act on their own, and their steps interleave in every order.

A fairness assumption concerns only calls that change the state. Weak fairness of an operation says: if the operation stays permitted forever from some moment on, it happens again and again. Strong fairness says: if the operation is permitted again and again, even with interruptions, it happens again and again.

- Weak fairness, for each client, of the return of everything it holds at a moment when it wants nothing.
- Weak fairness, for each client, of `Allocate` to that client with any set.
- Weak fairness of `Schedule`.

There is no fairness for `Request`, or for the return of only a part.

## Steps, states, and counts

- One call of one operation is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- An operation is permitted when all its conditions hold. A permitted call that changes nothing is still a step.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps or a log.
- The count of an operation is a sum over all reachable states. Each state adds the number of permitted choices of the operation's parameters, times the number of results when the effect leaves a choice open.
- A state is blocked when no operation is permitted in it. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

In every state:

- `TypeInvariant`. Clients want and hold only existing resources, and the waiting list contains only clients.
- `ResourceMutex`. Two different clients never hold the same resource.
- `AllocatorInvariant`. The four statements below are all true. They give one verdict together.
  - Every client on the waiting list wants something.
  - Every client that `Schedule` would add to the list wants something.
  - No client on the list holds a resource that an earlier client on the list wants.
  - Everything that a listed client wants is in the union of three sets: the free resources, the resources that earlier clients on the list want or hold, and the resources held by clients that are not on the list.

Over time, with the fairness above:

- `ClientsWillReturn`. For each client, whenever it wants nothing, it later holds nothing, at that moment or after it.
- `ClientsWillObtain`. For each client and each resource, whenever the client wants the resource, it later holds the resource.
- `InfOftenSatisfied`. Each client is again and again in a state where it wants nothing.

Without the fairness assumptions, all three properties over time are violated.

## Faulty version

`Allocate` no longer checks the clients that are earlier on the waiting list. All its other conditions stay. A client that keeps coming back can then overtake an earlier one forever. `AllocatorInvariant`, `ClientsWillObtain`, and `InfOftenSatisfied` are violated. The other properties still hold, and no state is blocked.
