# What the elevator model does not state directly

## Not stated

- **`TemporalInvariant`.** The USE grammar has no temporal operator.
- **The set of initial states.** The requirements have 64, one for each floor and destination of two persons and each floor of two elevators. A USE run starts from one object diagram, and the language has no initial predicate. `building.cmd` builds what all 64 share. `start.cmd` and three scenarios each add one choice of places.

## Stated indirectly

- **Fairness.** USE gives fairness to a `process` operation, and a class has at most one. Each fair operation of an elevator is therefore a class of its own: `Opening`, `Entering`, `Exiting`, `Stopping` with `fair`, and `Closing`, `Moving` with `fair+`. `Calling` does the same for `callElevator`. These 14 objects are not entities of the requirements. They never change, so they add no states.
- **The set of active calls.** `Call` is a class with the four pairs of a floor and a direction as objects. The attribute `active` marks the members of the set. A set of tuples would be closer to the text. It could not carry the strong fairness of `DispatchElevator` for each pair.
- **"A person is on a floor or in an elevator".** `Floor` and `Elevator` share the abstract class `Place`, and `place[1]` gives exactly one of them. The cost is a cast with `oclAsType(Floor)` where the text says "the floor of the person".
- **"The other elevator is in place too".** `canMove` asks for another elevator that is in place. With two elevators the two readings are the same.
- **The next floor may not exist.** `nextFloor` returns a set with one floor or none.
- **`NoDeadlock`, `TypeInvariant`, `SafetyInvariant`.** They speak about the whole building. USE needs a context class for an invariant, so they stand in `Floor` and USE evaluates them once for each floor.
- **The sizes.** Only `building.cmd` fixes them.
