# The TLA+ plugin in the proof chain: cost, gaps, and the next investment

This report covers the TLA+ plugin on the branch `TLA+` at commit `b6d76292`, the merge of unit U12. A first version was written at commit `9bb186b9`, the merge of U11. Each number is labeled measured, read, inferred or estimated. Measured means a script in `docs/proof-chain/metrics/` produced it at `b6d76292`. The last section lists the commands.

## Summary

- The TLA+ plugin is the judge that every other part of the proof chain depends on. It explores every behavior of a model within finite bounds, and it returns a counterexample when a property fails.
- The plugin accepts none of the 43 USE examples that ship with USE and have operations. Measured by running the plugin. The first version of this report gave 10 of 43, from a regular expression on the model text. That count did not run the plugin.
- With the minimal annotation `@tla(objects="1")` on each class, the plugin accepts 3 of the 43. Measured. In all 3, TLC explores 1 state and runs no operation, because no operation has a step role. Measured. A green check on these models proves nothing about their operations. Issue #256 tracks this silent pass.
- Unit U12 changed no acceptance on this corpus. The plugin at `9bb186b9` and at `b6d76292` gives the same verdict, the same codes and the same 1,480 refusal lines on the 43 annotated models. Measured.
- Postconditions are still the best next investment. They block 7 of the 43 annotated models on their own. Measured. Navigation, which unit U13a plans, is refused in 16 of the 43. Measured.
- Inheritance is still a poor next investment. No annotated model is blocked by inheritance alone. Measured.
- A model can cover at most about 34.5 of 100 risk points, even if the plugin accepts every model. The code bridge, unbounded proofs, and tests on the code cover the rest. Estimated.

## Sources

The analysis read these files on the branch `TLA+` at `b6d76292`:

- `prototypes/use-to-tla/TLA-PROTOCOL.md`, `prototypes/use-to-tla/RESUME.md`, and `prototypes/use-to-tla/analysis/recommendations.md`.
- `p2p/tla-plugin/plan.md`, `p2p/tla-plugin/shape.md`, and `p2p/tla-plugin/decisions.tsv`.
- `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/RefusalCode.java`, `read/StateLowering.java`, `read/ExprLowering.java`, and `tlc/TlcRunner.java`.
- `docs/proof-chain-roadmap.md` and the annex in `docs/proof-chain/`.

The measurements use two corpora of USE models. The first is the 85 examples in `use-core/src/main`, of which 43 have operations. The second is the 266 models in `use-gui/src/it`, of which 130 have operations. Neither corpus was written for the plugin. The corpora show which constructs ordinary UML modeling uses.

## The plugin's role in the proof chain

The proof chain is a sequence of automatic judges. Their verdicts, taken together, justify the acceptance of generated code. Generators propose models, code, proofs, scenarios, and mutants. Only judges give verdicts. A judge is a tool that gives a verdict without a language model.

| Judge | Question it answers | Scope |
|---|---|---|
| USE checker | Is this state or this step valid against the invariants, preconditions, and postconditions? | One state or one scenario |
| ModelValidator | Does an instance exist that satisfies every invariant? | Snapshots, within bounds |
| TLA+ plugin with TLC | Can any behavior break a safety, liveness, or refinement property? | Every behavior, within bounds |
| Filmstrip with the ModelValidator | Does each operation keep an invariant, from any state that satisfies it? | Short sequences, unreachable states included |
| TLAPS | Do the safety invariants and the refinement hold at every size? | No bound |
| Lean | Do the pure functions satisfy their lemmas for every input? | No bound |
| Code bridge | Does the code still match the model? | Structure, and atomicity with trace validation |

Three decisions follow from this table.

**TLC stays first.** TLC finds counterexamples. A failed proof gives none. A generator that tries to prove a false statement gets no signal. So the chain runs TLC before any prover, and the provers only work on statements that TLC did not refute.

**TLAPS comes before Lean for the parts with state.** TLAPS proves the `.tla` file that the plugin already generates, so it needs no second translator. It handles invariants over sets and integers, and it handles refinement natively. Lean has a smaller trusted base, because its kernel checks every proof. Lean is the better tool for pure functions. One choice is still open. `recommendations.md` advises proving the pure functions of the code with LemmaScript or Thalès, and not translating the USE model to Lean. The roadmap proposes translating the pure part of the plugin's intermediate representation. The roadmap must pick one.

**Lean does not make TLA+ obsolete.** Lean can express everything TLA+ expresses. Without TLC, the chain loses its automatic counterexamples. It also loses the cross-check between two independent translations of the same model, which is how the protocol finds translator bugs. Liveness stays on TLC in every option, because liveness proofs are still hard in TLAPS and in Lean.

## What the plugin cost to build

`pr_metrics.py` measures the figures below on the first-parent merges of the branch `TLA+`.

| Phase | Dates | Measure |
|---|---|---|
| Prototype | 28 November to 8 December | 14 merged changes to useCore, about 5,500 changed lines in `use-core`. The prototype translator has 5,106 lines of Java. Read from the first version |
| Production units U1 to U3 and the guard unit | 9 December | Imported with PR #57, about 11,200 lines. Read from the first version |
| Production units U4 to U12 | 14 December 18:44 to 15 December 20:53 | 9 PRs: #207, #214, #223, #225, #231, #234, #236, #237, and #253. 15,247 lines of plugin code and tests. Measured |
| Plugin at U12 | 15 December | 6,376 lines of main code, 14,341 lines of tests and checks, and 5,527 lines of verification skills. Measured |

The plugin grew by 273 lines of main code, 772 lines of tests and checks, and 174 lines of skills from U11 to U12. Measured with the same count at both commits. The test count includes `plugins/TlaPlugin/checks/`, so it is higher than the 12,835 lines of the first version.

One production unit is one PR. U5 to U12 changed 1,691 lines of plugin code and tests per PR on average, with a range of 1,295 to 2,041. Measured. The merges of U4 to U12 are 3.3 hours apart on average. That time is wall-clock time. It includes parallel work and CI waits, so it is not effort.

The plan has 14 units and a guard unit: U1 to U13 and U13a. U13 (state reductions) and U13a (self-model regeneration, with navigation in the USE adapter) remain. Read from `p2p/tla-plugin/plan.md`. At the same rate, the plugin will end at about 30,000 lines. Estimated.

## What the plugin does not cover yet

### Every model needs settings before the plugin reads it

The plugin refuses a class that has no `objects` setting, with `UNKNOWN_MODEL_ELEMENT` (`read/StateLowering.java`, line 200). A plain USE model has no `@tla` settings, so the plugin refuses all 43 examples. Measured. An operation with no step role is "left alone: nothing can call them" (`read/StateLowering.java`, line 388). The run then has no step, and TLC checks only the initial state. Measured on the 3 accepted models. Each spec has `Next == FALSE`, and TLC reports 1 distinct state. Issue #256 tracks this silent pass.

### Constructs that useCore supports and the plugin refuses

The plugin refuses these constructs with a named code, although useCore and its checker already support them. Each count is the number of annotated examples, among the 43, that print the code. Measured with `live_acceptance.py`.

| Code | Examples | What it refuses |
|---|--:|---|
| `UNKNOWN_EXPRESSION` | 21 | Navigation in 16 examples, enumeration literals in 8, `forAll` over two variables or a non-Set range in 8, an object used as a collection (`ExpObjAsSet`) in 5, `oclIsKindOf` in 3 |
| `POSTCONDITION` | 19 | Every postcondition of every operation |
| `UNKNOWN_OPERATION` | 15 | `asSet` of a Bag or an OrderedSet, `isDefined`, `size`, `includes` and `isEmpty` on an OrderedSet, `substring` |
| `GENERALIZATION` | 14 | A class with a parent |
| `AGGREGATION` | 12 | Aggregation and composition |
| `ENUM_TYPE` | 11 | Enumerations |
| `ABSTRACT_CLASS` | 10 | Abstract classes |
| `REAL_TYPE` | 8 | `Real` attributes and expressions |
| `ORDERED_END` | 8 | Ordered association ends |
| `UNKNOWN_TYPE` | 7 | `Date` and other types, and some collection types of attributes |
| `DATA_TYPE` | 6 | Data type declarations |
| `NARY_ASSOCIATION` | 3 | Associations with more than two ends |
| `END_CONSTRAINT` | 3 | Constraints on association ends |
| `STATE_MACHINE` | 2 | Protocol state machines |
| `DERIVED_ATTRIBUTE` | 2 | Derived attributes |
| `DERIVED_END` | 1 | Derived association ends |
| `ASSOCIATION_CLASS` | 1 | Association classes |

A refused stage can hide the refusals of a later stage. The counts are therefore lower bounds.

The type `Real` is out of reach for TLC, because TLC does not compute with real numbers.

The static count of `use_corpus.py` misses three of these causes: the `objects` setting, data types and state machines. Its pattern for data types finds none of the 6 examples that `DATA_TYPE` refuses. Measured.

### Which constructs unlock the most models

The table orders the refusal codes greedily. Each row adds the code that accepts the most annotated examples once the earlier codes are lowered. The counts are upper bounds, because a later stage can still refuse a model. Measured on the codes, inferred as an order.

| Lowered code | Accepted examples |
|---|--:|
| None, with `@tla(objects="1")` on each class | 3 |
| `POSTCONDITION` | 10 |
| `DATA_TYPE` | 13 |
| `REAL_TYPE` | 15 |
| `STATE_MACHINE` | 17 |
| `UNKNOWN_EXPRESSION` | 19 |
| `AGGREGATION`, `GENERALIZATION`, `ENUM_TYPE` | 22 |
| `UNKNOWN_OPERATION` | 27 |
| Every code | 43 |

### Changes that need useCore

Most gaps close in the plugin, in Filmstrip, or with annotations that USE checks and then ignores. Four changes modify the grammar, the evaluator, or the checker of useCore:

1. `opexit` checks a `modifies` clause.
2. A SOIL statement raises a named error that the model expects.
3. The evaluator uses the same integer arithmetic as the code, when the code has bounded integers. Today USE wraps at 32 bits with no error (issue #54).
4. A SOIL statement accepts an annotation, so that each label links to a suspension point in the code.

A fifth change, the restart of a process, is needed only if the chain must cover crash and restart faults.

### What only Filmstrip can do

TLC only explores states that the initial state can reach. Filmstrip, with the ModelValidator, starts from any state that satisfies an invariant. So Filmstrip is the only tool here that can check whether an invariant is inductive in one step. That check should run before any TLAPS proof. Filmstrip has two known problems. Its output has redefined association ends that the ModelValidator rejects, as `recommendations.md` records. `TLA-PROTOCOL.md` also records Filmstrip as not convincing.

### The gap annex

`docs/proof-chain/chain-gaps.md` lists the status of 30 elements for each tool, with evidence that a script checks. Gap G18, "the initial state set is empty", is closed in the plugin. The code `VACUOUS_RUN` refuses such a run. The annex still lists 26 gaps, where it should list 25. Measured with `chain_gaps.py --check`.

G18 covers an empty set of initial states only. A run with initial states and no step passes. Measured on the 3 accepted examples. The annex has no gap for that case. Issue #256 tracks it.

## Cost against risk coverage

### Method

The risk covered after each step is a sum over seven risk categories. Each category adds the product of its weight, the coverage rate of the tools in that category, and the share of models that the plugin accepts. The acceptance in `risk_model.py` comes from `use_corpus.py`, so it is static. The weights, the coverage rates, and the costs are estimates. They are constants in `risk_model.py`, so you can change them and rerun the table.

| Risk category | Weight |
|---|--:|
| Wrong local computation | 25 |
| Invariant broken after a sequence of calls | 15 |
| Concurrency: races, deadlocks, and starvation | 10 |
| Errors, faults, and overflows | 15 |
| Code drifts from the specification | 10 |
| Misunderstood requirement | 15 |
| Outside the model | 10 |

The cost unit is one production unit of the plugin, as measured above. The step costs are sized against those units.

### Results

`risk_model.py` gives the same table at `b6d76292` as at `9bb186b9`, because U12 changed none of the constructs that `use_corpus.py` detects. Measured.

| Step | Cost | Cumulative cost | Shipped examples accepted | Risk covered | GUI tests accepted | Risk covered |
|---|--:|--:|--:|--:|--:|--:|
| Plugin at U12 | 0 | 0 | 23 % | 5.1 | 60 % | 13.2 |
| Postconditions | 0.5 | 0.5 | 42 % | 11.3 | 82 % | 22.2 |
| Enumerations | 0.3 | 0.8 | 49 % | 13.2 | 85 % | 23.1 |
| Inheritance and abstract classes | 1.5 | 2.3 | 51 % | 13.8 | 93 % | 25.1 |
| Aggregation and composition | 0.5 | 2.8 | 58 % | 16.1 | 93 % | 25.8 |
| Rest of ordinary UML | 2.9 | 5.7 | 77 % | 21.3 | 98 % | 27.1 |
| Expected errors | 1.2 | 6.9 | 77 % | 24.8 | 98 % | 31.5 |
| Aligned arithmetic | 1.2 | 8.1 | 77 % | 25.9 | 98 % | 33.0 |
| Verdict registry | 1.0 | 9.1 | 77 % | 26.5 | 98 % | 33.7 |

The live acceptance is much lower than the static acceptance in the table. On the shipped examples, the plugin accepts 0 % of plain models and 7 % of annotated ones, against 23 % in the first row. Every acceptance in this table is therefore an upper bound. The order of the steps holds, because the live single-code counts give the same ranking: postconditions first, inheritance late.

### Findings

**Postconditions give the best return.** They block 7 annotated examples alone, more than any other code. Measured. They also let TLC check the result of each operation. That second effect raises the coverage of wrong local computations, the heaviest risk category.

**Navigation is the largest expression gap.** It is refused in 16 of the 43 annotated examples. U13a plans navigation in the USE adapter, so the plan already pays for it.

**Data types and state machines cost little.** A data type that nothing reads can be omitted with no effect on behavior. Three annotated examples are blocked by `DATA_TYPE` alone. Measured.

**Inheritance gives the worst return.** No annotated example is blocked by inheritance alone, and the greedy order adds it late. Measured.

**Expected errors return more than inheritance.** They need a change to useCore, but they add a risk category that the plugin does not cover today, instead of only opening more models.

**The model has a ceiling.** With every model accepted, the model covers about 34.5 points of 100. The remaining risk needs the code bridge, unbounded proofs, and tests on the code. A part of it cannot close at all. Verification shows that the code matches the specification. It cannot show that the specification matches the intent of the people who wrote it. Human review of the model, scenarios replayed in front of those people, and mutation testing of the properties reduce that part. They do not remove it.

## What the analysis got wrong on the way

The analysis was corrected five times. Each correction changed a number or a recommendation.

1. **Accepted models are not covered risk.** An early answer counted the models that the plugin accepts. On that measure, inheritance looked like the target. Many unlocked models have no operations, and inheritance unlocks few models with operations once postconditions and enumerations are in. The risk-weighted measure reverses the recommendation.
2. **A guessed parameter drove a chart.** One chart rested on a guessed 30 % share of accepted models. The measured acceptance replaced it.
3. **The annex had a false gap.** G18 was marked as missing, but `VACUOUS_RUN` already handles it.
4. **Some earlier figures are guesses.** These figures came without a measurement, so treat them as orders of magnitude only. The full chain would cost about 4 times the plugin. Classic tests cover about 36 % of the risk, the plugin with a working bridge about 60 %, and the full chain about 78 %.
5. **Static acceptance is not acceptance.** The first version reported 10 of 43 examples as accepted, from a regular expression. Running the plugin gives 0 of 43, and 3 of 43 with the minimal settings. Those 3 runs check one state each.

## Limits

- The weights, the coverage rates, and the step costs are estimates. The acceptance, the refusal codes, and the build history are measured.
- `use_corpus.py` detects constructs with regular expressions on the `.use` files. `live_acceptance.py` runs the plugin, but only on the shipped examples, and only with the `objects` setting added.
- `live_acceptance.py` runs `tla out`, which translates and writes the spec. It does not run TLC. A model that `tla out` accepts can still fail in TLC.
- The two corpora are not models written for verification.
- The wall-clock times include parallel work and CI waits.

## Recommended next steps

1. Make every passing verdict state its scope, and refuse a run in which no step can fire. Today such a run exits 0 (issue #256). See `tla-plugin-ci-readiness.md`.
2. Finish U13 and U13a, as `p2p/tla-plugin/plan.md` orders them. U13a lowers navigation.
3. Lower postconditions, or omit them with an explicit "not checked by TLC" status. Then omit data types that nothing reads.
4. Add expected errors. That step needs a SOIL statement, its evaluation in useCore, and its translation in the plugin.
5. Feed `risk_model.py` with the live acceptance of `live_acceptance.py`, and run it on the GUI test models too.
6. Close G18 in `docs/proof-chain/chain-gaps.tsv` and `docs/proof-chain/chain-gap-items.tsv`, and add a gap for a run with no step.
7. Add inheritance after these steps, and only if the models that users write need it.

## Regenerate the numbers

Run the commands below from the repository root, at commit `b6d76292` of the branch `TLA+`. `<work>` is an empty scratch folder. The live run takes about 2 minutes after the build.

```sh
python3 -I docs/proof-chain/metrics/pr_metrics.py . origin/TLA+ 2026-11-01
python3 -I docs/proof-chain/metrics/use_corpus.py .
python3 -I docs/proof-chain/metrics/risk_model.py .
python3 -I .claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py --check
bazel build //use-assembly:use_home
python3 -I docs/proof-chain/metrics/live_acceptance.py . bazel-bin/use-assembly/use_home <work> > docs/proof-chain/metrics/live-acceptance.tsv
```

`pr_metrics.py` prints one row for each merged PR, with its changed lines by area. `use_corpus.py` prints how many models use each refused construct, by regular expression. `risk_model.py` prints the results table. `chain_gaps.py --check` checks the annex. `live_acceptance.py` runs the `tla out` command on each shipped example with operations, once as written and once with `@tla(objects="1")` before each class. It writes one row per example with the exit status, the verdict, and the refusal codes.
