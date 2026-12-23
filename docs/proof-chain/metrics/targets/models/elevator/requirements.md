# Elevators of a building

Persons call elevators, enter them, and leave at their destination. The system sends an elevator to each call. Every person who waits must arrive.

## Entities, relations, and sizes

All persons, elevators, and floors exist from the start. No object is created or destroyed.

- **Floor**, 2 floors, numbered 1 and 2.
- **Person**, 2 objects. A person is either on a floor or in an elevator. A person has a destination floor and is waiting or not waiting. A person in an elevator still counts as waiting until the person leaves it.
- **Elevator**, 2 objects, numbered 1 and 2. An elevator is at a floor. Its direction is up, down, or stationary. Its doors are open or closed. It has a set of pressed floor buttons.
- **Call**. A call is a pair of a floor and a direction, up or down. The system keeps the set of active calls. Two calls with the same floor and direction are the same call.

These terms are used below:

- The *direction from floor a to floor b* is up when b is higher than a. Otherwise it is down, also when a and b are equal.
- An elevator *is in place for* a call when it is at the floor of the call and its direction is the direction of the call.
- The *group that waits* at floor f for direction d is the set of persons who are on floor f, are waiting, and whose direction from f to their destination is d.
- The *next floor* of an elevator is one floor up when its direction is up. It is one floor down when its direction is down or stationary. The next floor may not exist.

## What an observer sees

- For each person, the place (a floor or an elevator), the destination, and whether the person is waiting.
- The set of active calls.
- For each elevator, the floor, the direction, whether the doors are open, and the set of pressed buttons.

## Initial states

There are several initial states, one for each combination of a floor and a destination for each person and a floor for each elevator. The destination may equal the floor. In all of them, nobody is waiting, no call is active, and every elevator is stationary with closed doors and no pressed button.

## Operations

| Operation | Parameters | Permitted when | Effect |
| --- | --- | --- | --- |
| `PickNewDestination` | a person and a floor | The person is on a floor and is not waiting. The new floor is not the floor where the person is. | The new floor becomes the destination. It may already be the destination, and then the call changes nothing. |
| `CallElevator` | a person | The person is on a floor, is not waiting, and is not at the destination. | The person is now waiting. The call from this floor toward the destination becomes active, unless an elevator with open doors is in place for it. |
| `OpenElevatorDoors` | an elevator | The doors are closed. An active call exists that the elevator is in place for, or the button of its floor is pressed. | The doors open. The button of this floor is released. The call for this floor and the direction of the elevator is no longer active. |
| `EnterElevator` | an elevator | The doors are open. The elevator is not stationary. The group that waits at its floor for its direction is not empty. | The whole group enters in one step. The buttons of their destinations are pressed. They stay waiting. |
| `ExitElevator` | an elevator | The doors are open. At least one person in the elevator has this floor as destination. | All such persons leave in one step. They are on this floor and no longer waiting. |
| `CloseElevatorDoors` | an elevator | The doors are open. `EnterElevator` and `ExitElevator` are both not permitted for this elevator. | The doors close. |
| `MoveElevator` | an elevator | The elevator is not stationary. The doors are closed. The button of its floor is not pressed. The next floor exists. For every active call that the elevator is in place for, the other elevator is in place too. | The elevator is at the next floor. |
| `StopElevator` | an elevator | The doors are closed. `OpenElevatorDoors` is not permitted for this elevator. The next floor does not exist. | The elevator becomes stationary. A stationary elevator at floor 1 can stop again, and then the call changes nothing. |
| `DispatchElevator` | a floor and a direction | The call for this floor and direction is active. At least one elevator is a candidate. | See the dispatch rule. |

The dispatch rule. An elevator is a candidate when it is stationary. It is also a candidate when its direction is the direction of the call, and either it is at the floor of the call or the direction from its floor to the floor of the call is the direction of the call. The system picks the candidate with the smallest distance to the floor of the call. When both have the same distance, it picks elevator 1. If the picked elevator is stationary, it is at the floor of the call at once, with the direction of the call. If the picked elevator is not stationary, the operation changes nothing. The call stays active in both cases.

## Concurrency and fairness

Each person, each elevator, and the dispatcher act on their own, and their steps interleave in every order.

A fairness assumption concerns only calls that change the state. Weak fairness of an operation says: if the operation stays permitted forever from some moment on, it happens again and again. Strong fairness says: if the operation is permitted again and again, even with interruptions, it happens again and again.

- Weak fairness of `CallElevator`, for each person.
- Weak fairness of `OpenElevatorDoors`, `EnterElevator`, `ExitElevator`, and `StopElevator`, for each elevator.
- Strong fairness of `CloseElevatorDoors` and `MoveElevator`, for each elevator.
- Strong fairness of `DispatchElevator`, for each pair of a floor and a direction.

There is no fairness for `PickNewDestination`.

## Steps, states, and counts

- One call of one operation is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- An operation is permitted when all its conditions hold. A permitted call that changes nothing is still a step.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps or a log.
- The count of an operation is a sum over all reachable states. Each state adds the number of permitted choices of the operation's parameters, times the number of results when the effect leaves a choice open.
- A state is blocked when no operation is permitted in it. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

- `NoDeadlock`. No reachable state is blocked.
- `TypeInvariant`. Every fact has one of the values listed above.
- `SafetyInvariant`. In every state, the three statements below are all true. They give one verdict together.
  - If a button is pressed in an elevator, at least one person in that elevator has that floor as destination.
  - If a person is in an elevator that is not at the destination of the person, the direction of the elevator is the direction from its floor to that destination.
  - For every active call, the group that waits at its floor for its direction is not empty.
- `TemporalInvariant`. With the fairness above, the two statements below are both true. They give one verdict together.
  - Whenever a call is active, at that moment or later an elevator is in place for it.
  - Whenever a person is waiting, at that moment or later the person is on the destination floor.

Without the fairness assumptions, `TemporalInvariant` is violated.

## Faulty version

`CloseElevatorDoors` no longer checks `ExitElevator`. The doors can close before a person has left, and the elevator keeps the person inside. `NoDeadlock`, `SafetyInvariant`, and `TemporalInvariant` are violated. `TypeInvariant` still holds.
