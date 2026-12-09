# Phase A synthesis: closing the gaps between USE and TLA+

This note combines `gaps.md`, which reads USE's source, and `sources.md`, which reads TLA+, PlusCal and neighbouring work. It ranks the gaps by risk and cost, gives two or three ways to close each of the riskiest, and picks the cheapest probe that tells them apart. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred. Every cost below is inferred, from the file counts in `gaps.md`.

## The finding that changes the plan

The three riskiest unknowns in `gaps.md` all assume that the transformed USE must hold a call open across several steps:

1. SOIL runs a body through recursive Java calls, so it cannot stop at a label without a small-step interpreter (read, `MSequenceStatement.execute`).
2. `MSystem` has one call stack and one variable environment (read, `MSystem.java:91` and `:100`).
3. A refinement mapping must match objects across two pools.

PlusCal does not hold calls open either. It compiles each label into its own atomic action, guarded by `pc[self]` (read, `sources.md` 1.1 and 1.2, Bakery.tla lines 119-123). It also keeps the local variables of each process in the state, as the `UNCHANGED` list at Bakery.tla line 123 suggests (inferred). USE can do the same thing at the model level. A labelled operation becomes one record object per call, holding its `pc` and its locals, and one atomic operation per segment, guarded on `pc`. Every segment is an ordinary SOIL operation that USE 7.5 already executes, and that the translator already turns into one TLA+ action (inferred).

If that holds, unknowns 1 and 2 disappear: no call ever spans two commands, so the evaluator and the call stack stay as they are. Unknown 3 shrinks but stays open. The split model keeps the classes of the atomic model and adds the call records, so the mapping must hide the records, map each `pc`, and map object identity, which `gaps.md` 13.8 says is done by hand today. Whether the segment form holds is the first thing to measure, because it is cheap and it decides the cost of everything else.

The current translator limits the form (read by an independent check, `translator/plugin/src/org/tzi/use/plugin/tla/Ops.java`):

- A body may create a call record with a plain `new BirthCall`, drawn from a pool (`Ops.java:815-816`, `:892-899`). It refuses a named `new`, `destroy` and `oclIsNew` (`:894`, `:871`, `REPORT.md:223`). The pool is therefore a hard cap on calls, and an exhausted pool disables the step.
- A segment cannot call another operation (`Ops.java:870`, `:885`). Nested labelled calls are out of scope for the probe.
- A postcondition is checked against the state before the last segment only (`Ops.java:733-760`). The call record must store the entry values that the postcondition reads.

## Decision needed before any notation: what a false precondition means

TLA+ reads a false guard as "this step is not enabled". USE reads a false precondition as a failed call and pauses with an error (measured, `gaps.md` notion 3 and probe P1b, `MSystem.java:536-546`). With guards, a USE model with tight preconditions deadlocks in TLC where USE only reports failures. The derived spec needs one rule, chosen once:

- **A. Every precondition is a guard.** Simple. TLC's deadlock check then reports any state where no operation applies, which may be noise for open models.
- **B. A marked precondition is a guard, the others stay errors.** An annotation per precondition, for example `@guard`. TLC checks unmarked ones as safety properties. One more notion for the author to learn.
- **C. Guards are a separate clause.** A grammar change, and the clearest notation. It costs the most.

B is the smallest change that keeps both meanings available, and it is the target. It is not implemented. The translator already applies A, since it turns every `pre` into a guard (`Ops.java:633`, `:659`), while USE still reports a false `pre` as an error. The phase B probe therefore uses A, and its replays in USE stay within enabled steps.

## The three high-risk gaps, with ways to close each

### Step granularity (rank 1)

| Way | Language | Checker | Risk |
|---|---|---|---|
| **A. Compile labels to segment operations** | An annotation that names the segments, or a `label` statement | None. A source-to-source tool writes the segment operations and the call class | Nested calls are refused by the translator today. The record pool caps the number of calls |
| **B. Small-step SOIL interpreter** | A `label` statement in `Soil.gpart` | Rewrite statement execution to pause and resume, about 10 files | High. Rollback over several steps is undefined |
| **C. Keep atomic operations and refine** | A second, split model written by hand | None | The author maintains two models, which is the duplication the owner rejected |

A is the PlusCal route. It is the one to measure first.

### Processes (rank 2)

| Way | Language | Checker | Risk |
|---|---|---|---|
| **A. Callers are objects** | A class marked as a process. Its objects own call records | None, if step granularity uses way A | Process count is bounded by the pool, which TLC needs anyway |
| **B. A call stack per process in `MSystem`** | A process annotation | Split the stack and environment, about 7 files, plus PPC handlers and GUI | High. Touches every caller of `fCallStack` |
| **C. No processes, only interleaving of segments** | Nothing | Nothing | Cannot say "one caller at a time" or fairness per caller |

A follows from step granularity A at no extra cost.

### Refinement (rank 3)

| Way | Language | Checker | Risk |
|---|---|---|---|
| **A. An annotation maps the split model to the atomic one** | A model-level annotation naming the abstract model | None. TLC checks `Split => Atomic!Spec` | USE cannot check the refinement itself, only TLC can |
| **B. A refinement clause with an object mapping** | Grammar and metamodel | A mapping evaluator, 8 files or more | High. Two pools and fairness transfer |
| **C. Derive the atomic model from the split one** | None | None | Proves nothing the derivation did not assume |

If step granularity A holds, way A may be enough. The mapping hides the call records, maps each `pc`, and maps object identity. Whether the derivation can write it is not measured.

## The other gaps

They are low or medium risk and follow from the choices above. The cost classes come from the `gaps.md` ranking, where they are inferred.

- **Await (rank 4)** is a guard on a segment. It comes with step granularity A and guard rule B.
- **Temporal properties (rank 5)** need a grammar, metamodel and evaluator change, about 5 files. TOCL gives a syntax that already exists (read, `sources.md` 2.3). **Fairness (rank 10)** is an annotation that the derivation copies into the spec. USE does not evaluate either, so their fidelity judge is TLC against the hand-written probe only.
- **Nondeterminism (rank 6)** needs a choice statement in the grammar, which USE executes by asking, or by trying each value in a replay. The translator emits `\E v \in S`.
- **Frame (rank 7)** is computed by the derivation for operations with a SOIL body. For contract-only operations it needs an annotation and an evaluator change (`gaps.md` 9.4).
- **Constants, bounds, environment, Init, invariants (ranks 9 to 14)** move from the settings file into annotations in the model.

## What stays out of reach

- Where the real code splits an operation can only come from the author. Nothing infers it (inferred, `TLA-HYPOTHESIS.md`).
- Unbounded object creation has no TLC model. A pool bound is always part of the derived spec (read, `sources.md` section 3).
- USE cannot evaluate liveness on a finite trace. Only TLC judges temporal properties.

## The next phases, designed from this synthesis

**Phase B: does compiling labels to segment operations work, with no change to USE?** Cost: one probe model, by hand.

1. Write the `birth` defect from `TLA-HYPOTHESIS.md` section 1 by hand in the segment form: a `BirthCall` class with `pc` and the chosen name, `birthCheck` and `birthWrite` as two atomic operations guarded on `pc`. Records come from a fixed pool, created with a plain `new BirthCall` (settings `objects BirthCall n`, `Ops.java:462-466`), with no `destroy` and no `oclIsNew`.
2. Run it in USE 7.5, unchanged. The scenario that interleaves two calls must reach the duplicate name.
3. Translate it with the current prototype and run TLC. It must find the `nameIsUnique` violation. The one-step version finds none in 385 states (measured earlier).
4. Write the same probe by hand in PlusCal, with two processes and two labels. Compare the counterexample and the number of distinct states, after hiding the call records.
5. Replay TLC's counterexample in USE as operation calls. It must agree step by step.

Done when all five hold, or when one fails with a recorded reason. If it holds, phases C and D price only a notation and a source-to-source tool, not an evaluator rewrite.

**Phase C: the notation and the tool.** Choose between an annotation and a `label` statement for segments, through the `architect` skill. Build the tool that writes the segment form, then rerun phase B with it.

**Phase D: processes, fairness and temporal properties** on the same probe, then on one of the three fresh models.

Phase B comes first because it is the cheapest run that can remove the two highest risks. If it fails, way B for step granularity is the fallback, and its cost is the one `gaps.md` gives.
