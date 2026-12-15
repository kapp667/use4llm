# Review of the TLA+ plugin after unit U12

This review closes units U5 to U12 of `p2p/tla-plugin/plan.md` and opens the replanning of the plugin. It states what the units delivered, where the plugin falls short of use in a real CI, and which decisions follow. Every claim links to the file that holds its evidence. Start here to rebuild the chain of documents without any other context.

The review was made at commit `b6d76292` of the branch `TLA+`, the merge of U12. Each number is labeled measured, read, inferred or estimated, with the meaning that `tla-plugin-ci-readiness.md` gives these labels.

## The verdict

The plugin is correct on what it lowers. It cannot yet be a CI gate on an ordinary USE model, and the only passes measured on shipped examples check nothing.

- No construct that the plugin lowers was found to give a wrong verdict. Each unit added a verification skill that fails on a broken jar. Read in the unit records.
- The plugin accepts 0 of the 43 shipped USE examples that have operations. With `@tla(objects="1")` on each class it accepts 3, at U11 and at U12 alike. Measured.
- The 3 accepted examples have no settings step, so their spec has `Next == FALSE`. TLC explores 1 state, `tla -check` exits 0, and nothing says that no operation was checked. Measured. Issue #256 tracks this silent pass.

## What U5 to U12 delivered

Eight units, one PR each, merged into `TLA+`:

| Unit | PR | Lowered constructs | Records |
|---|---|---|---|
| U5 | #214 | Labels, `goto`, labelled `while`, `await` | `prototypes/use-to-tla/units/plugin-U5/` |
| U6 | #223 | `process` operations | `prototypes/use-to-tla/units/plugin-U6/` |
| U7 | #225 | `either`, `with`, `any` | `prototypes/use-to-tla/units/plugin-U7/` |
| U8 | #231 | Procedure calls | `prototypes/use-to-tla/units/plugin-U8/` |
| U9 | #234 | `refines atomic` | `prototypes/use-to-tla/units/plugin-U9/` |
| U10 | #236 | `oclIsEnabled()` as `ENABLED` | `prototypes/use-to-tla/units/plugin-U10/` |
| U11 | #237 | Scalar and set expressions | `prototypes/use-to-tla/units/plugin-U11/` |
| U12 | #253 | Collections, maps, limits, settings-step parameters | `prototypes/use-to-tla/units/plugin-U12/` |

The 8 PRs changed 13,526 lines of plugin code and tests. At U12 the plugin has 6,376 lines of main code, 14,341 lines of tests and checks, 9 verification skills, 28 shell journeys and 68 refusal codes. Measured. `tla-plugin-ci-readiness.md`, section "What U5 to U12 delivered", gives the details.

## Where it falls short

1. **Acceptance did not move.** U5 to U10 lowered concurrency that the shipped examples do not use. U11 and U12 lowered expressions, but each example is also refused for other constructs. Measured with `docs/proof-chain/metrics/live_acceptance.py`.
2. **A pass does not state its scope.** See issue #256.
3. **The plugin refuses a whole model for one element.** `tla-plugin-block-refusal.md` explains the effects. U13a is one of them: the plugin refused its own model for three constructs, and the model was restricted to what the plugin accepts (`p2p/tla-plugin/plan.md`, U2 and U11 sections).
4. **Nothing is ready for a CI job yet.**
   - The verdict is console text only. Measured.
   - A refusal and a violated property both exit 2. Measured.
   - The TLC timeout never fires (#209). Read.
   - The README names no supported platform (#245).
5. **The unit findings stayed open.** Nine issues hold 36 items. Read.

The units were ordered by risk to the prototype's hypothesis, not by value to a user, and no unit measured acceptance on a corpus of real models. Inferred. Each unit was correct, but no check showed that the sum moved toward a real model.

## Decisions taken in this review

| Decision | Record |
|---|---|
| Unit U13a is abandoned before it starts. U13 stays planned. The order after U12 waits for the replanning | `p2p/tla-plugin/plan.md`, section U13a, and the two rows of 2026-12-15T21:00 in `p2p/tla-plugin/decisions.tsv` |
| Acceptance is measured by running the plugin, not by matching model text | `docs/proof-chain/metrics/live_acceptance.py` and `live-acceptance.tsv` |
| Translating a slice of a model waits until every verdict states its scope and a partial pass has its own exit status | `tla-plugin-block-refusal.md` |

## What comes next

The replanning starts from the task hierarchy in `tla-plugin-ci-readiness.md`. That hierarchy is a proposal until the project adopts it. Its first five tasks close every measured or read path to a silent wrong verdict in the plugin, for about 0.8 plugin unit. Estimated. Issue #256 is the most urgent.

## The document chain

Read in this order to rebuild the whole review.

1. This file.
2. `docs/proof-chain/tla-plugin-ci-readiness.md`: the usability frontier, the open issues by class, the shortest path, what waits, and the ranked task hierarchy.
3. `docs/proof-chain/tla-plugin-block-refusal.md`: the whole-model refusal, its effects, and the rules a slice-translating plugin must follow.
4. `docs/proof-chain/tla-plugin-analysis.md`: the cost of the plugin and the risk coverage of each next investment.
5. `docs/proof-chain/metrics/`: the scripts behind every measured number, with `live-acceptance.tsv`.
6. `p2p/tla-plugin/plan.md` and `p2p/tla-plugin/decisions.tsv`: the unit plan and every decision of the run.
7. `docs/proof-chain-roadmap.md` and `docs/proof-chain/chain-gaps.md`: the roadmap that the proposed changes would amend.
8. `prototypes/use-to-tla/RESUME.md`: the state file, which points here.

Issues opened or updated by this review: #256 (the silent pass), #254 (`asSet` of a Bag), #220 (item 1 partly stale), #255 (the planted-fault step runs without a cache), and #217 (a plugin change reruns every `use_home` test).
