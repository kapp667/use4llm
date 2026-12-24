# Phase C: the notation for split points, chosen

Two designers wrote a candidate each, without seeing the other's work: `notation-arena/candidate-1.md` and `notation-arena/candidate-2.md`. This note picks a base, grafts the best parts of the other, and states what phase D must build and measure. No cross-judge ran, because every model available was Claude and the arena skill wants a judge from another vendor.

## The two candidates

- **Candidate 1, a `label` statement.** The author writes `label write:` before a statement in a SOIL body. The fork's grammar gains one rule, and the fork's USE runs a labelled operation as one atomic call. A `Split` stage inside `tlaops` rewrites the model into the segment form of phase B.
- **Candidate 2, marker calls.** The author writes `self.mark('write')` in the body. `mark` is an ordinary operation with an empty body and an `@label()` annotation. USE does not change at all. A separate `tlasplit` command writes the segment form.

Both keep the split points in the body, under a name, and both reject an annotation that lists statement positions. An edit to the body would move those positions silently. Both compile the body in continuation style, as PlusCal does, and both refuse nested calls in version 1.

## Scores

| Criterion | Candidate 1 | Candidate 2 |
|---|---|---|
| The split points have one owner | Yes, the body | Yes, the body. The digest adds a second record of the code |
| USE executes the notation with a defined meaning | Yes. `MLabelledStatement` runs its inner statement | Yes. The marker is a no-op call |
| Cost in USE | Grammar and metamodel, 4 files, no evaluator change | None |
| Notation an author can read | `label write:`, as in PlusCal | `self.mark('write')`, a fake operation in the domain model |
| Open items covered | All, with fewer new concepts | All, with `@guard` and a digest |
| Phase D probe | Exact match with phase B's measured target | Match on abstract states only |

## The pick: candidate 1 as the base

The owner's goal is to transform USE, not to fit the current USE. Candidate 2's main advantage, "it parses today", is fitting the current USE. Its price is a fake `mark` operation in every class that has a split operation. That operation is part of the domain model, so the bridge to the code would see an operation the code does not have. Candidate 1 pays 4 files in USE, none of them in the evaluator, and gets a notation that reads like PlusCal and means one thing.

Candidate 1 also decides the guard question with no new annotation. A precondition of an operation that a settings step calls is a guard, which is what the translator already does. A precondition of a nested callee is an obligation and is checked. Candidate 2 needs `@guard(names=...)` on each precondition for the same result.

## What the base takes from candidate 2

1. **The entry segment needs no label.** The statements before the first label form the entry segment. Candidate 1 required a label on the first statement, which adds a rule that the author can get wrong.
2. **A second refinement check.** Candidate 2 predicts that a version of `birth` that computes `free` in the `write` segment refines the atomic operation. The phase D probe adds it, next to candidate 1's check that the racy version does not refine.
3. **Determinism.** An operation with no label is copied byte for byte, and two runs give identical output. That becomes a phase D criterion.
4. **The limit of any hand-placed label.** If a lock in the code makes a region atomic that the model splits, TLC reports a defect the code does not have. Replaying the trace against the code shows that the interleaving cannot happen. If the code has a split the model lacks, nothing reports it. A review of the code's concurrent regions is the only way to find it. Candidate 1's section on the bridge to the code now says so.
5. **The reason to rewrite before translating.** If the translator split operations on its own, `pc` and the locals would exist only in TLA+, and USE could not replay a trace. The segment model must be a USE file that both tools read.

## What is rejected

- **The marker call** (candidate 2). It puts a fake operation in the domain model. It stays as a fallback if the grammar change turns out harder than 4 files.
- **The digest in `@split(digest=...)`** (candidate 2). The bridge to the code already compares labels with markers in the code, and replays the code's traces in the segment model. A digest adds a value that a person must update by hand on every change to the code.
- **Keeping a local as a plain local when only one segment uses it** (candidate 2). It makes the state smaller, but the output no longer matches phase B's target, so the first probe could not compare them exactly. It can come later, as an optimisation with its own measurement.

## The design, in short

- **Notation.** `label L: statement` in SOIL. `label` is a keyword only in that position, so a model with an attribute named `label` still parses. A `while` that contains a label must have a label itself. A label inside a `for` is refused.
- **USE.** One new rule in `SoilBase.gpart`, an AST node, an `MLabelledStatement` that runs its inner statement, and one visitor method. The evaluator and the call stack do not change.
- **Translator.** `Split.java` applies rules 1 to 9 of candidate 1. `Settings.java` accepts `calls C::o N [reuse]`. `TlaOpsCommand.java` runs `Split` first. `Ops.java` checks an invariant marked `@tla(at="quiescent")` only when no call is open, and writes the refinement property.
- **Records.** A call record stays in `done`. With `reuse`, a finished record can start a new call, so `N` bounds the calls open at once.
- **Postconditions.** Each `e@pre` is stored in the record at entry. The postcondition is checked when the call reaches `done`.

## Checks on the cited facts

These were rechecked against the source before this note was written (read):

- `Annotatable` keeps its annotations in a `Map<String, MElementAnnotation>` keyed by name, so an operation can carry only one annotation of each name.
- Invariant clauses accept annotations: `invariantClause` starts with `annotationSet` in `USEBase.gpart`.
- The translator writes `CHECK_DEADLOCK FALSE` (`Ops.java:304`).
- The cited `Ops.java` lines about guards, nested calls and `destroy` were already checked in the synthesis.

The grammar rule, `Split`, the `reuse` option and the refinement check were not built. The candidates measured only probes in stock USE 7.5:

- the label is refused there;
- a hand-compiled `incBy` loses an update;
- a finished record can be reused.

## Phase D: build it and measure it

Phase D builds the grammar change in the fork and the `Split` stage. It passes when all of the following hold. A failure is recorded with its reason.

1. The fork parses the labelled `birth` and `incBy`, and a model with an attribute named `label`.
2. In the fork's USE, the labelled `birth` runs atomically, and `nameIsUnique` holds in both scenarios.
3. `tlaops` with `calls Person::birth 2` writes a model equal to phase B's `birth-target.use`, up to a rename table, with 0 refusals. TLC finds the violation in 7 states, and the full graph has 257 distinct states.
4. The replay of that trace agrees: 9 of 9 states, and 6 of 6 verdicts.
5. With `label write:` removed, TLC finds no violation. An operation with no label is copied byte for byte, and two runs give identical output.
6. `incBy` with `calls Register::incBy 2` translates with 0 refusals. TLC reports the `added` postcondition violated, and the trace replays in USE.
7. The refinement check fails for the racy `birth` and holds for the version that computes `free` in `write`.

Phase D changes the fork of USE itself, in the use4llm repository, so it waits for the owner.
