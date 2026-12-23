# What the two-phase commit model does not state directly

## Stated indirectly

- **`FollowsCommitRule`.** The property is about every step, and USE has no constraint over a pair of states outside an operation. The model repeats it as a postcondition of all seven operations. An operation that somebody adds later escapes the property until it has the same postcondition. A direct assignment in the shell escapes it too.
- **The announcement of the outcome.** The requirements say that it always agrees with the status of the transaction manager. The model reads the status and has no second attribute.
- **`NoDeadlock`.** The invariant asks `oclIsEnabled()` of the four processes. Every operation belongs to a process, so a state with no enabled process is a blocked state.
- **`TPTypeOK`.** The enumerations give the values. The invariant adds that each fact is defined.
- **The sizes.** Only `start.cmd` fixes three resource managers.

Everything else in the requirements has a direct construct. There is no fairness assumption, so the two processes are plain `process` operations.
