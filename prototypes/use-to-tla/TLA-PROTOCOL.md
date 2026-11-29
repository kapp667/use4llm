# Protocol: transforming USE so a TLA+ model can derive from it

This plan finds out how far USE, its language and its checker, can be transformed to accept everything TLA+ needs, so that a TLA+ model derives from a USE model. Tick each box with its evidence. Record each decision as a row in `tla-protocol-log.tsv`. An agent that picks up the work reads both files first.

## Branches

The TLA+ work lives on a branch named `TLA+` in each repository:

- `TLA+` in kapp667/use4llm-plugins holds this protocol and the prototype translator. It started from `claude/brave-gauss-m0bmj8`, which stays untouched as an archive.
- `TLA+` in kapp667/use4llm holds the changes to USE itself, starting with the `label` statement and its two verification skills.

Both branches take `develop` by a merge, never a rebase, each time `develop` gains a pull request. They never push to `develop`. Once the hypothesis is proved and the work becomes a plugin, the owner merges them into `develop` and lifts the push guard.

## Push guard

`githooks/pre-push` refuses any push to `develop`, `main` or `master`. The same file is on both `TLA+` branches. Activate it in every checkout of either branch before the first push:

```
git config extensions.worktreeConfig true
git config --worktree core.hooksPath prototypes/use-to-tla/githooks
```

A dry-run push to `develop` is refused, and one to this branch goes through (measured).

## Goal

USE is what we transform. The current USE and the ModelValidator are not the reference.

For each notion TLA+ needs, answer three questions:

1. Can the USE language express it, and if not, what must be added?
2. Can the USE checker execute it, and if not, what must be added?
3. What does the addition cost, and what stays out of reach?

Fidelity is then judged against the transformed USE, whose semantics we define on purpose. It is also judged against a reference that does not depend on USE: the same probe written by hand in TLA+ or PlusCal.

The ModelValidator only checks that test models are well formed, and only when that check is worth its cost.

## Skills applied and what they left

| Skill | What it produced | What it changed |
|---|---|---|
| `principle-attack-the-premise` | A probe in USE 7.5: `!openter` refuses an operation with a SOIL body. Calls to a contract-only operation nest but never cross. | The route "annotate, then replay with `openter`" does not exist today. That is a checker gap to price, not a failure of the hypothesis. |
| `figure-it-out`, framing phase | The definition of done, scope and rigor below | The preliminary analysis comes before any language change. |
| `sharpen` | The four answers under "Sharpening the question" | An independent judge, the same probe hand-written in TLA+ or PlusCal, replaces conformance to USE 7.5. The work starts from TLA+'s definitions and USE's source, not from session summaries. |
| `reframe` | `analysis/sources.md`: 12 terms, 3 neighbouring fields, 6 omissions. PlusCal compiles each label to an atomic action guarded by `pc[self]` | The synthesis compiles labels to segment operations in USE itself, instead of making USE pause a call. It also puts the meaning of a false precondition first. |
| `architect`, routed to `arena` | Two notation designs, a label statement and marker calls, scored on a rubric in `analysis/notation.md` | The label statement wins, because the goal is to transform USE, not to fit it. The marker call stays as a fallback. The guard rule moves to the call site, so `@guard` is dropped |
| `principle-exhaust-the-design-space` | `analysis/synthesis.md`: three ways to close each high-risk gap, and three rules for preconditions | Phase B measures the cheapest way first. No notation is chosen yet. |

## Framing the preliminary analysis

**Definition of done.** The inventory is done when every notion in the TLA+ reference list has a complete row:

- what the USE language offers today, with file and line;
- what the USE checker does with it today, with file and line;
- the addition needed in the language, and the one needed in the checker;
- the rule that derives TLA+ from it;
- the cost class: none, annotation, metamodel, grammar or evaluator;
- the probe that would prove the addition.

**Scope.** About fourteen notions, each seen from the language side and the checker side. Two agents work in parallel, each in its own file.

**Rigor.** Medium for the inventory, which changes nothing. High for what follows, because a change to the language's semantics is hard to undo. Those changes go through the `architect` skill.

## Sharpening the question, with `sharpen`

1. **What an expert would do.** A semantic gap analysis, notion by notion, between TLA+'s semantics (states, actions, behaviours, stuttering, fairness) and USE's (system state, SOIL statement execution, the call stack). Then a translation whose correspondence is stated, not only shown on examples. The expert would also study the existing bridges into TLA+.
2. **The raw material.** TLA+'s definitions and the PlusCal manual, where labels mark atomic steps. USE's grammar (`*.gpart`), metamodel (`uml/mm`) and execution (`MSystem`, the SOIL statement classes). Not this session's summaries.
3. **Methods and tools.** A gap table, notion by notion. For each addition, the smallest change to the fork and a probe model. TLC as the downstream judge. The transformed USE shell to execute the new semantics.
4. **What proves it right, beyond us.** TLC accepts the derived spec and finds the seeded defects. The same probe hand-written in TLA+ or PlusCal gives the same state space and verdicts. The transformed USE runs the same scenario and agrees step by step.

## TLA+ reference list

The inventory extends it if the sources show more.

1. Variables and state
2. Initial state, `Init`
3. Actions, guards and effects
4. Step granularity: where an operation splits, like PlusCal labels
5. Concurrent processes or callers
6. Nondeterminism: choice of a value, choice of an action
7. Waiting on a condition, like `await`
8. Environment: what the outside world may do
9. Stuttering and frame: what an action leaves unchanged
10. Weak and strong fairness
11. Temporal properties: always, eventually, leads-to
12. Invariants and safety properties
13. Refinement mapping between two model levels
14. Constants, bounds, model values and symmetry

## Phase A: preliminary analysis, done

- [x] Gap inventory, with evidence from USE's source, in `analysis/gaps.md`. 14 notions, ranked. Citations to `MSystem.java:91`, `:100` and `MSequenceStatement.execute` rechecked
- [x] Domain terms and neighbouring work, with sources, in `analysis/sources.md`. The Bakery.tla citation rechecked
- [x] Synthesis: gaps ranked by cost and risk, with two or three ways to close each, in `analysis/synthesis.md`
- [x] The next phases, designed from the synthesis and not before, in `analysis/synthesis.md`

## Phase B: compile labels to segment operations, done

Results in `analysis/phase-b.md`. Rerun with `analysis/phase-b/run.sh <out dir>`, with `USE_HOME` and `TLA2TOOLS` set.

- [x] The `birth` probe in segment form, run in USE 7.5 unchanged. The interleaved scenario breaks `nameIsUnique`, and the serial control keeps it
- [x] The same probe through the current translator: 2 operations translated, 0 refused. TLC finds the `nameIsUnique` violation in a 5-state trace. The one-step version finds none in 9 states
- [x] The same probe hand-written in PlusCal: the same trace shape. Both state graphs project onto the same 35 abstract states. The totals, 45 and 46, differ for reasons the write-up accounts for state by state
- [x] TLC's counterexample replayed in USE, step by step: 7 of 7 states equal, 4 of 4 verdicts agree

## Phase C: the notation and the tool, done

- [x] Two independent designs, in `analysis/notation-arena/`. Each compares at least two notations and takes a position on every open item
- [x] A base picked against a written rubric, with grafts from the other design, in `analysis/notation.md`. The base is a SOIL `label L:` statement: 4 files in USE, none in the evaluator
- [x] The cited facts in USE's source and the translator rechecked
- [x] Phase D designed: build the grammar change and the `Split` stage, then 7 pass criteria in `analysis/notation.md`

## Phase D: build the notation and the `Split` stage, in progress

It changes the fork of USE itself, in the use4llm repository. Each unit goes to its own agent, and the lead checks it before giving out the next. Criteria numbers refer to `analysis/notation.md`.

A unit that changes USE follows the `use-mode` skill of use4llm-plugins and its `*-use` briefs, with three agents:

1. A spec writer, on Opus, measures today's behavior and writes numbered claims a test can check. It writes no code.
2. A test writer, on Sonnet, works from the spec alone. It commits failing tests, shown failing for the stated reason, and writes hidden end-to-end checks that it does not commit.
3. An implementer, on Haiku, gets the spec and the tests, never the hidden checks. It changes production code only, and never edits a test.

The lead then runs the hidden checks on the implementer's worktree and reads the diff.

A change to USE also goes down to the verification skills, with no drop in quality, so that it can be reused later:

- `create-verification-skill`: use4llm gets a `verify-use` skill that drives the real USE shell, with a feature map that includes the `label` statement. It is proved end to end before it counts.
- `create-formal-verification-skill`: USE's promise for the label, that a labelled operation ends in the same state as the same operation without labels, gets a check over generated inputs, with a coverage record and a sync commit. It must be shown failing on a broken variant.

Scope, set by the owner. This work changes USE and the prototype only. It does not maintain the other plugins: Filmstrip is not convincing, and the TLA+ work may replace it. The prototype stays light. Units D2 to D4 change the prototype's translator and go to one agent each, checked by the lead against the phase B and phase C numbers.

A first D1 attempt gave tests and code to one agent. It was stopped, and its commit is set aside, unused.

- [x] D1. The `label` statement in the fork: grammar, AST node, `MLabelledStatement`, a test, and a runnable USE. Criteria 1 and 2. In use4llm#25, with the three roles. The lead's run of the 9 hidden checks gives ALL PASS. The `verify-use` skill proves itself with a control that must fail. `verify-label-transparency` passes on 30 seeds in the lead's run, and fails on two broken variants of `MLabelledStatement.execute`
- [x] D2. The `Split` stage on straight-line bodies and `calls C::o N`. The labelled `birth` matches phase B's target. Criteria 3, 4 and 5. The lead's rerun of `analysis/phase-d/run-d2.sh`: 0 refusals. TLC finds the violation at depth 7, with 257 distinct states in the full graph, as in phase B. The replay agrees on 9 of 9 states and 6 of 6 verdicts. Without the label, no error in 45 states. Two runs give identical files. One difference from the target is left: the generated entry keeps `target.isDefined()` as its own precondition
- [x] D3. Loops, `if` across a split, postconditions with `@pre`, and `reuse`, on `incBy`. Criterion 6. The lead's rerun of `analysis/phase-d/run-d3.sh`: TLC reports `incBy`'s `added` postcondition violated, and the replay agrees on 11 of 11 states. `bump`, with a label inside an `if`, replays 8 of 8 states. With `reuse`, one record starts a second call after the first reaches `done`. `run-d2.sh` still passes
- [x] D4. Quiescent invariants and the refinement property. Criterion 7. D4a: the lead's rerun of `analysis/phase-d/run-d4a.sh` shows an invariant broken mid-call reported without `@tla(at="quiescent")` (3 states), no error with it (14 states), and a call that ends broken still reported; the fork loads the annotation unchanged. D4b: the lead's rerun of `run-d4b.sh` shows `Refines` violated for the racy `birth` (179 states, 6-state trace, replay 8 of 8), no error for the version that computes `free` in `write` (45 states), and a broken atomic spec caught. Limits: the counterexample is a race on the precondition `unborn`, not on `free`; the fixed `birth` is a single segment, so no call with two or more segments is yet shown refining

## Measurements so far

- USE 7.5 refuses `!openter` on an operation with a SOIL body (measured).
- For a contract-only operation, two calls opened one inside the other work, and a crossing order is refused (measured).
- USE 7.5 still pops a call after a failed `opexit`. This is use4llm#6, fixed on the fork's `develop` (measured).
