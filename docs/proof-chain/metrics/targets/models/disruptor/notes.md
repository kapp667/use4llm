# Disruptor: what the model could not state

## Not stated

- **`Liveliness`.** The USE grammar has no temporal operator, so no construct says that a moment comes after which a fact stays true. The invariant `Consumer::ReadsInOrder` states only the safety part: position `i` of a list holds the value `i`. A run in which a consumer never reads satisfies it.
- **Step counts.** The language has no construct for a sum over all reachable states.

## Stated, but not checked by a shell run

- **Weak fairness of the consumers.** `Consumer::run` is a `fair process`. A shell run takes the steps that you name, so no scenario shows the effect of the word `fair`.
- **`NoDataRaces`, `TypeOk`, `NoDeadlock`.** `check` judges the current state only. The scenarios and the random schedules below visit some states, not all of them.

## Stated indirectly

- **"The thread is at step 1 or step 2".** The label of the `process` holds it, and `step` prints it. A precondition also guards each operation against a direct `!` call, and it uses observed facts instead: a producer at step 2 is a writer of a slot, and a consumer at step 2 is a reader of a slot.
- **`NoDeadlock`.** The invariant `Producer::NoDeadlock` uses `oclIsEnabled()`. USE refuses `oclIsEnabled()` on an element of type `Thread` (`Undefined operation`), because only the subclasses declare a process. The invariant therefore names the producer and the consumers separately.
- **`TypeOk`.** USE checks the declared types. The three `TypeOk` invariants add the ranges and say that the cursors are defined.
- **Empty slot.** An undefined `value`.
- **Sizes.** `Size` and `MaxPublished` are constants. The one producer is a multiplicity. The number of consumers, three, is only in `start.cmd`.

## Added by the author

- `Consumer::ReadsInOrder`, described above.
- `Slot::Numbered`, because the requirements number the slots 0 to 3.

## What was checked

- `run-scenarios.sh` compares answers, errors, and invariant verdicts. It does not compare the line that says a `step` is blocked, so the scenarios also query `oclIsEnabled()`.
- A throwaway script ran 12 random schedules of up to 140 `step` commands on each version. It compared all observed facts, the four `oclIsEnabled()` values, and the number of failed invariants with a Python reading of the requirements. The 1691 states agreed for each version. The faulty version had a data race in 59 of them.
