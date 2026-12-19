# Phase B: the segment form on the birth probe

Phase A inferred that a labelled operation can be compiled at the model level, as PlusCal does: one call-record object per call, which holds `pc` and the locals, and one atomic SOIL operation per segment, guarded on `pc`. If that holds, USE's evaluator and call stack need no change. This note measures it on one probe, with USE 7.5.0 and the translator unchanged.

Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred. The probe files are in `analysis/phase-b/`. They were run from a scratch folder. `analysis/phase-b/generated/` holds the specs that `tlaops` wrote, for reading. `analysis/phase-b/run.sh <out dir>` reruns every step below and prints the numbers quoted here. It needs `USE_HOME` and `TLA2TOOLS`, and builds the translator from `translator/`.

## Verdict

The segment form holds on this probe. All four steps pass (measured):

| Step | Outcome |
|---|---|
| 1. USE 7.5, interleaved calls | Holds. `check` reports `nameIsUnique` FAILED |
| 2. Current translator and TLC | Holds. 0 refusals, violation found, 5-state trace |
| 3. Hand-written PlusCal | Holds. Same violation, same trace shape. The state counts differ by causes that are counted exactly |
| 4. Replay in USE | Holds. 7 of 7 states equal, 4 of 4 verdicts agree |

## The probe

`birth-segments.use` has two classes (read):

- `Person` with `name : String`, and the invariant `nameIsUnique`. Two different persons with a defined name have different names.
- `BirthCall`, the call record, with `pc`, `aName` and `free`.
  - `birthCheck(n)` is the call entry and the segment `check`. It stores `n`, records in `free` whether no person has that name, and sets `pc := 'write'`. Guard: `pc.isUndefined()`.
  - `birthWrite()` is the segment `write`. If `free`, it creates a person with a plain `new Person` and sets its name. It then sets `pc := 'done'`. Guard: `pc = 'write'`.

The person is created inside `birthWrite`, so no `new Person` step interleaves with the calls. A second model, `birth-target.use`, keeps civstat's shape instead: `birth` targets an existing person, which the record holds in an object-valued attribute `target : Person`. It is reported at the end.

`birth-atomic.use` is the contrast: one operation `birth(n)` with the uniqueness check as a precondition.

The settings (`segments.settings`) give 2 `Person`, 2 `BirthCall`, the names `'Ada'` and `'Bob'`, and two steps: `new BirthCall call birthCheck`, then `call BirthCall::birthWrite`. The grouped step creates the record and runs the first segment in one action, so the call entry is atomic with `check`. No body uses `destroy`, a named `new` or `oclIsNew`. Every `pre` is a guard (rule A of `synthesis.md`).

## Step 1. USE 7.5 reaches the duplicate name

Holds (measured). `scenario.cmd` creates two records, runs both checks with `'Ada'`, then both writes:

```
!c1.birthWrite()
check   ->  checking invariant (1) `Person::nameIsUnique': OK.
!c2.birthWrite()
check   ->  checking invariant (1) `Person::nameIsUnique': FAILED.
? Person.allInstances->collect(name)   ->  Bag{'Ada','Ada'} : Bag(String)
```

The control `scenario-serial.cmd` runs the same calls one after the other. The second check sees the name taken (`c2.free` is `false`), the invariant holds and one person exists (measured). This control shows that the failure in the first scenario comes from the interleaving, not from the model.

The same control then calls `birthWrite` on a record in `done`. USE reports `1 precondition in operation call ... does not hold: atWrite` and pauses the evaluation (measured). TLC reads the same guard as a disabled step. This is the mismatch that `synthesis.md` describes for rule A. Replays of TLC traces never hit it, because TLC only takes enabled steps (inferred).

## Step 2. The current translator and TLC find the violation

Holds (measured). `tlaops segments.settings` translates the model with `2 operations translated, 0 refused, 1 checks`. TLC with `nameIsUnique` as the invariant:

```
Error: Invariant Inv_Person_nameIsUnique is violated.
42 states generated, 34 distinct states found, 15 states left on queue.
The depth of the complete state graph search is 5.
```

The trace has 5 states, the initial state and 4 steps:

1. `new+call BirthCall::birthCheck` on `O_BirthCall1`, argument `"Ada"`.
2. The same on `O_BirthCall2`, argument `"Ada"`. `free` is `TRUE` for both.
3. `call BirthCall::birthWrite` on `O_BirthCall1`. `O_Person1` gets `"Ada"`.
4. The same on `O_BirthCall2`. `O_Person2` gets `"Ada"`. The invariant is false.

TLC without the invariant explores the full graph. It has 45 distinct states and depth 5 (measured). Step 3 explains this number.

The one-step contrast, `atomic.settings` on `birth-atomic.use`, finds no error in 9 distinct states, depth 3 (measured). The 9 are counted as follows (inferred from the generated spec, and matching the measured total):

- 1 initial state.
- 4 states after the first call: which record the step takes (`O_BirthCall1` or `O_BirthCall2`, since a step-level `new` picks any free object of the pool) times the name.
- 4 states after the second call: the other record, with the other name, since the precondition forbids the same one. The person always comes from `CHOOSE`, so it adds no branch.

The earlier figure of 385 states (`TLA-HYPOTHESIS.md` section 1) comes from civstat with 3 persons and the `marry`, `divorce` and `death` steps. It is not comparable to 9.

## Step 3. Hand-written PlusCal gives the same counterexample

Holds (measured). `BirthPcal.tla` has two processes, `Call \in {1, 2}`. Each process holds `n \in Names` and `free`, and runs the labels `check` and `write`. `pcal.trans` translates it and TLC finds:

```
Error: Invariant NameIsUnique is violated.
46 states generated, 38 distinct states found, 11 states left on queue.
The depth of the complete state graph search is 5.
```

The trace is `check(1)`, `check(2)`, `write(1)`, `write(2)`, with `n = <<"Ada", "Ada">>` and `names` ending at `<<"Ada", "Ada">>` (measured). This is the trace of step 2, with record `O_BirthCall<i>` in the place of process `i`. Both traces have 5 states.

The full PlusCal graph has 46 distinct states, depth 5 (measured).

### Why 45 and 46

`project.py` reads both full graphs from TLC's `-dump` and maps each state to one abstract state (measured, run by `run.sh`):

- For each call: `idle` if the call has not started, otherwise its `pc`, its name and its `free`. A missing record is `idle` on the generated side. On the PlusCal side, `pc = "check"` is `idle`, and the process's `n` is hidden.
- The names of the persons born, in birth order. On the generated side, this is `Person::name` of `O_Person1`, then `O_Person2`. A body `new` picks the person with `CHOOSE`, so the pool order is the birth order.

Its output:

```
generated spec: 45 states, 35 distinct st, 35 abstract states
PlusCal spec:   46 states, 35 abstract states
same abstract states on both sides: True
st per abstract state is always 1: True
generated states by number of last values per st: [(1, 25), (2, 10)]
PlusCal states by number of idle calls (2^idle): [(1, 26), (2, 8), (4, 1)]
```

Both specs reach the same 35 abstract states. Each side adds its own copies of some of them, for one reason each:

- **Generated, 35 + 10 = 45.** The variable `st` maps one to one onto the abstract state. The second variable, `last`, records the step that led to the state, with its receiver, its arguments and the state before it, for `@pre`. Ten abstract states are reached by two different last steps, so they count twice: 25 × 1 + 10 × 2 = 45. The ten are the 4 states where both calls wait at `write`, the 4 states where one call is `done` and the other waits at `write` with the other name, and the 2 final states with a duplicate name. In each of these, either call can be the one that moved last.
- **PlusCal, 35 + 11 = 46.** PlusCal picks `n` for each process in `Init`, so a call that has not started already carries a name. An abstract state with one idle call counts twice and the initial state counts four times: 26 × 1 + 8 × 2 + 1 × 4 = 46. The generated spec picks the name when the call starts, as an argument of the entry step, so it has no such copies.

The record pool adds no copies of its own. A step-level `new` lets the first call take either record, and that choice is the same as PlusCal choosing which process moves first (measured: the abstract sets are equal, and every abstract state has one `st`).

The two counts at the moment of the violation, 34 and 38, are partial counts of the breadth-first search when TLC meets the first bad state at depth 5. They follow from the same two causes and from the order in which TLC visits the successors at that depth (inferred, not analyzed further).

## Step 4. The counterexample replays in USE step by step

Holds (measured). `translator/scripts/replay.py commands` turns the TLC trace into USE commands:

```
!create O_BirthCall1 : BirthCall
!O_BirthCall1.birthCheck('Ada')
!create O_BirthCall2 : BirthCall
!O_BirthCall2.birthCheck('Ada')
!O_BirthCall1.birthWrite()
!O_BirthCall2.birthWrite()
```

Each grouped step becomes two commands, so `replay.py compare` also checks the state between `create` and the call. It compares 7 states for 4 steps: the initial state, then the state after `create` and after the call for each entry step, then the state after each write.

```
run  steps  states_compared  states_equal  use_errors  tlc_end                          use_end                     verdicts_compared  verdicts_agree  result
seg  4      7                7             0           invariant Person::nameIsUnique   inv Person::nameIsUnique    4                  4               agree
```

## The variant with an existing person

`birth-target.use` holds the receiver of the original operation in `target : Person`, and `birthWrite` writes `self.target.name`. Persons come from a `new Person` step, and `domain Person objects` gives the argument of `birthCheck` (`target.settings`). All results below are measured:

- `tlaops` translates it with 0 refusals.
- TLC finds the violation with a 7-state trace: 2 `new Person` steps, then the same 4 segment steps. The search stops at 208 distinct states. The full graph has 257 distinct states, depth 7.
- The replay agrees: 6 steps, 9 of 9 states equal, 6 of 6 verdicts agree.

No hand spec matches this variant, so 257 is not explained. It is reported only to show that an object-valued attribute for the receiver translates and replays.

## What this does not test

- **Postconditions.** The probe has none. The translator checks a postcondition against the state before the last segment only (`Ops.java:733-760`, read in `synthesis.md`), so a postcondition about the whole call must read entry values stored in the record (inferred).
- **Nested labelled calls.** The translator refuses a call inside a body (read, `Ops.java:870`, `:885`).
- **Records that end.** A record in `done` stays in the state, because `destroy` is refused. The pool size is the maximum number of calls in a behavior, and an empty pool disables the entry step (read, `Ops.java:898`).
- **An entry that is not atomic with the first segment.** The probe relies on the grouped step `new BirthCall call birthCheck`. If the first segment must not run at entry, an entry-only operation that sets `pc` to the first label costs one more step per call (inferred).
- **Fairness, processes as callers, and the refinement mapping.** These belong to phases C and D.
