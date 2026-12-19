# Recommendations for the USE to TLA+ work

The verification chain runs a USE model through the forked USE, the translator to TLA+, and TLC. The proof of concept should first establish that the forked USE runs the concurrency constructs faithfully. The plugin should then spend its effort on the bridge between the code and the USE model, more than on proofs about the model.

## Scope

- Branch `TLA+` of kapp667/use4llm holds the throwaway prototype, its protocol and the changes to USE, starting with the `label` statement.
- The prototype and its protocol first lived on `TLA+` of kapp667/use4llm-plugins, which is now frozen.
- The plugin will be a clean rewrite next to `plugins/ModelValidator/` and `plugins/FilmstripTransformation/`.

## Settle the concurrency question first

The riskiest open question is whether the forked USE runs `await` and `process` faithfully. [`roadmap.md`](roadmap.md) puts them last, in units U8 and U9. Settle the question earlier, in this order of priority:

1. Run a minimal slice through the whole chain. Use one `await`, two processes, and a toy model, and take them through the grammar, the evaluator, the translator, and TLC. The slice covers U8 and U9 without waiting for U4 to U7.
2. Use the PlusCal translator of `tla2tools.jar` as an independent judge for `label`, `either`, `with`, `await`, and `process`. Write the same algorithm in PlusCal and translate it. Then check with TLC that each of the two specs refines the other, as the civstat probe in `ops-probe/` does.
3. Keep the current rule that each unit has a broken variant the check must reject.
4. Leave to the plugin any work that does not change the answer of the proof of concept.

## Test the bridge between the code and the USE model

Every guarantee of the chain is about the model. A guarantee holds for the code only when the bridge is faithful, labels included.

- Test the bridge the way the translator is tested, with an oracle and mutants. Insert deliberate bugs in the bridge, and check that CI catches each one.
- Test where the labels cut the code, not only the states. Each label must match a point where the code yields: an I/O wait, an `await`, a lock release, or a network call.
- Record runs of the real code, and check that each run is a behavior that the generated spec allows.
- Measure conformance by replaying the recorded traces in USE. Do not assume it.

## Detect vacuous checks

A TLC run that reports no error counts only when the explored state space is not smaller than the real one.

- Read the TLC coverage report in CI, and fail CI when an action never fires.
- Review the environment settings: object pools, argument domains, and allowed steps. A domain that is too narrow hides behaviors.
- Check with the ModelValidator that the invariants have at least one instance. Contradictory invariants make every check pass.
- Have a person review the invariants, the properties, and the placement of the labels. No tool detects a missing property.

## Keep the ModelValidator for symbolic checks

The ModelValidator searches all states symbolically, not only the reachable states. It can take three checks:

- Static consistency. A valid instance exists, and no invariant is redundant.
- One-step inductiveness. The ModelValidator looks for a state that satisfies the invariant and the precondition, and whose next state violates the invariant. This check comes before a TLAPS proof.
- A second, independent translation. The ModelValidator translates to Kodkod, and the plugin translates to TLA+. When the two disagree on a reachable bad state, one of the two translations has a bug.

Before that, fix the defect found on 2026-11-28. The `filmstrip` command of the USE shell produces redefined association ends, and the ModelValidator rejects them. Decide the exact role of the ModelValidator once the plugin is written, as [`TLA-PROTOCOL.md`](../TLA-PROTOCOL.md) says.

## Keep the translator open to TLAPS

TLAPS would prove without bounds what TLC checks within bounds. The proof of concept does not need TLAPS, but the translator should not rule it out.

- Replace each `Assert` that reports an undefined value or a multiplicity violation with an error variable and an invariant that forbids the error state. TLC reports a false `Assert` as an error. A TLAPS proof does not see it.
- Keep the TLC-only operators `TLCEval`, `SortSeq`, and `Permutations` apart, so that proofs do not depend on them. `SortSeq` is defined with `CHOOSE`, and `CHOOSE` makes proofs hard.
- Keep the `CONSTANTS` and `ASSUME` form that unit U2 introduced, and emit a `TypeOK` invariant.
- Keep byte-exact regeneration. Proofs depend on the generated names.
- Probe TLAPS on the generated civstat spec. Try to prove one invariant.

## Document each semantic gap

Each gap between the semantics of USE and the real execution is a place where a passing check can be wrong.

- Numbers. For each USE type, state the matching type in the code and how overflow is handled. The chain refuses `Real` today.
- The OCL undefined value. Define what it maps to in the code: `null`, `undefined`, or an exception.
- Strings. Length and comparison can differ between USE and the language of the code.

Document each gap in the specification of the fork, with a bridge test that covers it.

## Use proof tools where the risk is

A proof about the model covers only the risk that comes from the bounds. The larger risks are the bridge, the code between two labels, and the properties. A proof about the model does not reach them.

- Do not translate the USE model to Lean for now.
- Make an exception for the few invariants whose violation would cost the most, such as authorization or data integrity. For those, an unbounded proof in TLAPS or Lean is worth its cost.
- Prove the critical pure functions of the code instead, in Lean through LemmaScript or Thalès. Good targets are numeric computations, data structures, and value ranges.
- Keep the translators algorithmic. A translation error is silent, but the proof kernel rejects a wrong proof. Agents write proofs, not translations.

## What the chain guarantees

Within the explored bounds, the chain establishes three facts. The model is consistent. Each operation preserves the invariants. No sequence of operations reaches a bad state, with the interleavings between labels included. On each finite instance, the TLC verdict is a proof by exhaustion.

The chain can miss these defects:

- a bug that appears only beyond the bounds, such as an overflow or a capacity effect
- a wrong computation between two labels, when the bridge observes only the traces of the operations
- a label that does not match where the code yields
- an environment so narrow that a run with no error proves nothing
- a missing or weak property
- anything that is not modeled, such as timeouts, partial failures, and third-party libraries

## Order of work

The proof of concept settles the concurrency question first. The plugin then strengthens the weak links of the chain.

Proof of concept:

1. A minimal end-to-end slice with one `await` and two processes.
2. A judge built on the PlusCal translator of `tla2tools.jar`.
3. The remaining roadmap units, in this order: U3, U4, U8, U9, then U5 to U7.
4. A TLAPS probe on the generated civstat spec.

Plugin:

5. A clean rewrite of the translator, with an error variable in place of `Assert`.
6. An oracle and mutants for the bridge, and the check of recorded runs.
7. TLC action coverage and a ModelValidator consistency check in CI.
8. A one-step inductiveness check with the ModelValidator.
9. Lean proofs of the critical pure functions of the code.
