# The TLA+ plugin refuses whole models

The TLA+ plugin refuses a whole USE model as soon as the model holds one element that the plugin cannot translate. This document explains why the plugin does this and what it does to the proof chain and to end-to-end tests. It then proposes a target that removes whole-model refusal without a wrong verdict. It describes the branch `TLA+` at commit `b6d76292`, the merge of unit U12. File paths are relative to `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/` unless they start at the repository root. Each number is labeled measured, read or inferred.

## Summary

The plugin refuses the whole model whenever it refuses any element. One element that it cannot translate, even an unused one, stops it from writing the spec. This choice meets the exit criterion of stage 0 in `docs/proof-chain-roadmap.md`. It has three consequences:

- An end-to-end test that uses USE's checker as its oracle needs postconditions, and the plugin refuses every model that has one.
- A CI job, or a contributor who wants a green check, is pushed to delete properties from the reference model.
- The plugin is all or nothing. It accepts a model whole or not at all.

The proposed target is a plugin that is total on the language that USE's checker accepts. For every model that USE accepts, the plugin returns a translated slice and a report that gives each element a status.

The project's guarantee is that a tool gives the right answer or refuses with an explicit message. The target keeps that guarantee only under the rules in "Rules that keep the guarantee". The most important rule already applies at U12, before any slicing. A pass must state what it checked. Today a pass can check one state and no operation, and it exits 0. Measured. Issue #256 tracks this silent pass.

## What the code does

### A refused stage passes nothing on

`api/Refused.java`, line 5, reads: "A stage that refused. It holds every refusal the stage found, never a partial value." The reading stages return an `Outcome`, which is either `Ok` or `Refused`. No stage passes on part of its result.

### Refusals cover the whole model

The plugin refuses elements because they are present in the model. It does not check whether anything uses them.

| Codes | Place | Scope of the refusal |
|---|---|---|
| `IMPORTED_MODEL`, `DATA_TYPE`, `SIGNAL` and `ENUM_TYPE` | `read/StateLowering.java`, method `modelLevel()`, lines 158 to 162 | Each element that the model declares |
| `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE`, and `UNKNOWN_MODEL_ELEMENT` for a class with no `objects` setting | `read/StateLowering.java`, method `classShape()`, lines 185 to 203 | Each class of the model, except association classes |
| `POSTCONDITION` | `read/StateLowering.java`, method `operation()`, line 393 | Each operation of each class |
| `INACTIVE_INVARIANT` and `NEGATED_INVARIANT` | `read/StateLowering.java`, method `invariants()`, lines 482 and 486 | Each invariant of the model |

The loop at lines 91 and 92 calls `operation()` for every operation of every class. In `operation()`, the postcondition test comes before the plugin reads the operation's role. So an operation that nothing calls, and that has no role, still blocks the translation when it has a postcondition.

The plugin refuses all 43 USE examples that ship with USE and have operations, as written. Measured. With `@tla(objects="1")` added before each class, it still refuses 40 and prints 1,480 refusal lines. `POSTCONDITION` appears in 19 examples and is the only code in 7 of them. `docs/proof-chain/metrics/live-acceptance.tsv` holds the rows.

### No element can be excluded

`read/SettingsTable.java` reserves the key `@tla skip` on invariants, at line 114. The key is bound to the rule `unsupported`. Writing it gives the refusal `SETTING_UNSUPPORTED`.

### The refusal is clean, but a pass does not say what it covers

The plugin collects every refusal of a stage in one pass. Each refusal has a code from `api/RefusalCode.java`, a named element, and a position in the source. `shell/Reporter.java` writes each refusal with `Log.error`, so `use -q` exits with status 2. A TLC verdict other than "no error" also exits with status 2.

The first version of this diagnostic concluded that the plugin is not resilient, but never gives a wrong verdict. Two facts at U12 qualify that conclusion:

- **A pass can check nothing the model does.** An operation with no step role is "left alone: nothing can call them" (`read/StateLowering.java`, line 388). With no role in the model, the spec has `Next == FALSE`. TLC checks the initial state, finds no error, and `tla -check` prints nothing and exits 0 under `-q`. Measured on the 3 annotated examples that the plugin accepts: `Cars`, `CallSequence` and `RecursiveOperations`. Each run explored 1 distinct state. The verdict is true for what TLC explored. Nothing tells the user that TLC explored no operation. Issue #256 tracks this silent pass.
- **Two open defects can change a verdict in silence.** A stale atomic module is not part of the digest that `OUTPUT_MIXED` checks (issue #233, item 1). An `@tla` annotation on an attribute, an association, a condition or an enumeration is dropped with no refusal (issue #238).

## Consequences

### The end-to-end oracle and the plugin exclude each other

An end-to-end test design for the chain uses USE's checker as its oracle. That oracle judges postconditions on the real state. The plugin refuses every model with a postcondition. So one model cannot give both paths generated by TLC and a full oracle today.

### The plugin pushes users to cut the reference model

When a plugin refusal blocks a CI job or an acceptance criterion, the shortest way to a green check is to delete from the model what the plugin refuses. Postconditions go first, then enumerations, inheritance and existential invariants. The judge itself stays untouched, because the chain's rules forbid changing a judge.

This result contradicts principle 1 of the roadmap, which says that the amended USE model is the only source of the specification. Stage 1 of the roadmap says the same: "The chain is worth only as much as the models it accepts." With whole-model refusal, models adapt to the translator.

The settings make the pressure worse. A plain model must gain an `objects` setting on each class and a step role on each operation before TLC explores anything. Measured above.

### TLC treats a trap as a failure

`shell/Reporter.java` reports every TLC verdict other than "no error" as an error. A trap property exists to get a trace, so its violation is the expected result. The traps of gap G15 therefore need a mode in which a violated trap counts as success and the trace is exported.

## What an omission does to the behaviors

A resilient plugin omits elements. So the useful question is what each omission does to the set of behaviors of the spec. Whether the plugin can translate the element matters less. The table sorts omissions into four categories.

| Category | Examples | Effect on behaviors | TLC verdicts that stay valid | Traces usable in end-to-end tests |
|---|---|---|---|---|
| 1. Property not checked | Postcondition, inactive, negated or existential invariant | Same behaviors, fewer checks | All, for the properties that are checked | Yes |
| 2. Dead declaration | An enumeration, signal or data type that no translated element uses | Same behaviors | All | Yes |
| 3. Closed slice | An operation or a class, with everything that refers to it | Fewer behaviors. The slice is an under-approximation | Counterexamples stay real. "Holds within bounds" holds for the slice only | Yes. Coverage is incomplete, and the report says so |
| 4. Guard or type | A precondition clause ignored, an enumeration widened to a string, a `for` body skipped | More or different behaviors | None. Counterexamples can be false | No. Paths can be impossible in the real model |

Categories 1, 2 and 3 are safe. Category 4 never is. A flag that "builds from what it can handle" without this distinction would give false greens and false reds. This project exists to remove that kind of verdict.

Category 4 reduces to category 3. When an element that the plugin cannot translate sits in the body of an operation, the plugin removes the whole operation and everything that depends on it. The only failure left is an empty slice, for example when the element sits in `Init`. The code `VACUOUS_RUN` already reports an empty set of initial states.

An operation with no step role is already a closed slice of category 3 at U12. The plugin removes it, and the report does not say so (issue #256). The target below turns that silent removal into a stated one.

## The target: a total plugin

The plugin becomes usable on reference models when it is total on the language that USE's checker accepts. For every model that USE accepts, it returns two results:

- A translated slice, which can be smaller than the model.
- A machine-readable report that gives each element of the model one of three statuses: translated, omitted with no effect, or removed with its slice.

The plugin never refuses a model whole again.

## Rules that keep the guarantee

A slice changes what a green verdict means. "Holds within bounds, on slice T" is not "holds within bounds". The target keeps the guarantee only if every rule below holds. The first four rules come from the first version of this diagnostic. The last four are new at U12.

1. The plugin omits only categories 1, 2 and 3. A postcondition is not category 1, although the table above lists it there. USE fails and undoes a call whose postcondition is false: on the fork, a second `inc()` under `post: self.x < 2` prints "postcondition false in operation call" and leaves `x` at 1 (measured). A spec without the postcondition has more behaviors, so the plugin removes the operation as category 3.
2. The plugin treats a category 4 element inside a kept element as a removal of the kept element. If that element is `Init`, the slice is empty, and the run is refused with `VACUOUS_RUN`.
3. The dependency analysis is transitive. A kept invariant that reads an attribute of a removed class is removed too.
4. Every verdict carries its scope. Under `-q`, a partial pass exits with a status distinct from a full pass.
5. The lowering decides the category of each construct from its own table, one row per construct. A construct with no row is refused. The plugin never falls back to an omission.
6. A partial pass fails a CI job by default. The job accepts a partial pass only when its configuration names the slice it expects, so a smaller slice fails the job.
7. A run in which no step can fire is never a full pass. Today it exits 0. Under the target it is a partial pass with an empty set of actions, or a refusal.
8. The report lists each omitted property by name, with the status "not checked". A property never moves from "not checked" to "validated" because the run passed.

Under these rules, the target keeps the guarantee. Every answer is either right for its stated scope, or an explicit refusal. Without rule 4 or rule 6, it does not, because a CI job would read a partial pass as a full one.

## Two judges check the target

**Fidelity of what is kept.** Each translated element is translated exactly. The current protocol already checks this, with a hand-written spec and a replay in USE.

**Correctness of the slice.** The behaviors of the slice must be included in those of the full model. The judge replays each trace that TLC produces on the slice in USE, on the full reference model. It judges postconditions and invariants at each step. A trace that USE refuses proves a slicing defect. This differential judge follows principle 5 of the roadmap and reuses R17. A slicer that keeps one dependent element too many must fail this judge.

## Safeguards that need no plugin change

Three measures remove the pressure on the reference model. The first two do not touch the plugin.

1. **A plugin refusal does not block the build.** It gives the status "Refused" to the properties that it covers, as the status table of the roadmap says. CI fails on a silent or wrong verdict, not on an explicit refusal.
2. **A monotonicity judge compares the model between two commits.** It counts invariants, preconditions, postconditions, enumeration literals and multiplicities. A change that removes some of them is refused unless a reviewer accepts a stated reason.
3. **The plugin reads a projection, never the reference model.** A generated step extracts the translatable fragment and publishes the list of what it removed. This is the external form of the target above.

## Proposed order of work

The changes go from the smallest to the most structural. Each one stays in the plugin and does not change useCore.

| Order | Change | Effect |
|---|---|---|
| 1 | Every pass states its scope: steps, operations left alone, invariants and properties checked, distinct states. A run with no step is not a full pass | The silent pass measured on 3 of 3 accepted examples becomes explicit (issue #256) |
| 2 | Postconditions delegated to USE. `operation()` lists them in the report with the status "not checked" and does not refuse | The full model becomes translatable for operations that have a body. TLC paths and the USE oracle coexist |
| 3 | The key `@tla skip` implemented on invariants | A skipped invariant has the status "not attempted" and never counts as validated |
| 4 | Dead declarations omitted | An enumeration or a data type that nothing translated uses no longer blocks. Three annotated examples are blocked by `DATA_TYPE` alone |
| 5 | Closed slices, a slice report, and a distinct exit status | The plugin becomes total |
| 6 | The differential slice judge, by replay in USE | Each run checks that the slicing is correct |
| 7 | A witness mode for traps, with trace export | The traps of G15 produce scenarios instead of a failure |

Change 1 is new at U12. It comes first because changes 2 to 5 each add a way for a pass to cover less than the model. Each of them keeps the guarantee only once the verdict states its scope.

## How to measure usefulness

Once the plugin is total, its translation coverage measures its usefulness. Translation coverage is the share of the actions and properties of the reference model that the slice holds. Each construct added to the translator, for example gaps G01 to G06 of stage 1, raises that number instead of unlocking whole models.

The way to raise that number is to improve the translator. Deleting a property from the model no longer raises it.

## Proposal for the roadmap

Stage 0 has this exit criterion: "the production plugin translates the model, runs TLC, and refuses with a named code each construct it cannot handle." This document proposes to state the scope of a refusal and of a pass.

**Hypothesis.** For every model that USE accepts, the plugin can return a slice whose behaviors are included in those of the full model, with an explicit status for each omitted element.

**Confirmed if**, on the reference models, no model that USE accepts is refused whole, every trace produced on a slice is accepted by USE on the full model, and the differential judge detects a deliberately wrong slicing.

**Invalidated if** a common construct cannot be isolated in any non-empty closed slice. The roadmap must then name the models that the chain does not cover.
