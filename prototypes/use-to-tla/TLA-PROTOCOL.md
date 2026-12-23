# Protocol: transforming USE so a TLA+ model can derive from it

This plan finds out how far USE, its language and its checker, can be transformed to accept everything TLA+ needs, so that a TLA+ model derives from a USE model. Tick each box with its evidence. Record each decision as a row in `tla-protocol-log.tsv`. An agent that picks up the work reads both files first.

## Branches

The TLA+ work lives in one repository, kapp667/use4llm, on its branch `TLA+`. The repository holds USE, its bundled plugins under `plugins/`, this protocol and the prototype translator. The rules on branches are:

- Each unit is one PR to `TLA+`, even when it changes both USE and a plugin.
- Every PR of this work targets `TLA+`. Nothing goes into `develop` until the owner says so.
- `claude/brave-gauss-m0bmj8` stays an archive in both repositories, with PR #43 of kapp667/use4llm-plugins and PR #3 of kapp667/use4llm. `CLAUDE.md` lists what nobody may do to them.
- use4llm is a hard fork of upstream USE. An upstream commit arrives by `git cherry-pick -x` in a PR to `TLA+`, never by a merge. P9 of `plugins/docs/monorepo-migration-plan.md` runs the weekly intake.
- kapp667/use4llm-plugins, where the plugins and this protocol lived until their import, is frozen and takes no new PR. P11 of the migration plan archives it. `.claude/hooks/tla-pr-target.py` refuses a PR created, changed or merged there.

`TLA+` takes `develop` by a merge, never a rebase or a force-push, each time `develop` gains a pull request. It never pushes to `develop`. Once the hypothesis is proved and the work becomes a plugin, the owner merges `TLA+` into `develop` and lifts the push guard. Until then nothing from this work goes into `develop`: no pull request from it targets `develop`, and nobody asks the owner when to merge. Every unit starts from a fresh `origin/TLA+`, which has `develop` merged in, never from `develop`. A unit is merged back into `TLA+` with `--no-ff`, and a change to USE is merged only there. `ci/tla-base-check.sh` refuses a `TLA+` behind `develop` and a unit merged from a branch cut from `develop`. The ModelValidator's code may change when the work needs it and the change serves the work's goal. Such a change takes the three roles, and a change that USE and the ModelValidator must make together goes into one pull request. Open an issue for a ModelValidator failure that the current goal does not need fixed. A SAT verdict counts only when USE's `check` accepts the state.

While a unit is open, save its briefs, spec, evidence and hidden checks after each role with `prototypes/use-to-tla/ci/save-open-unit.sh <unit scratch dir> <unit name>`. The script pushes them to `claude/open-unit-<unit name>`, a branch with its own history that holds only the unit's records and is never merged. The paths go through the scrubbing of `save-unit.py`, and the push goes through the pre-push hook. Give an implementer a worktree of the unit's code branch only. A new session recovers the records with `git fetch origin claude/open-unit-<unit name>` and `git archive FETCH_HEAD prototypes/use-to-tla/units/<unit name> | tar -x -C <folder>`. After the unit merges, `save-unit.py` saves its hidden checks, its Markdown evidence and the evidence files that the decision log cites on `TLA+`. It saves no briefs and no other raw outputs.

Pull requests of this work follow two rules:

- The owner's rule (2026-12-08): the GitHub CI is the gate of a unit. Push the unit to a
  `claude/<topic>-<ts>` branch, open a draft PR to `TLA+`, and merge it once its CI is green.
  The full `tla-ci.sh` does not run locally.
- Every PR, the session branch's included, targets `TLA+`, and its CI is judged there. A showcase PR to `develop` says "do not merge" in its title and is never merged.

## Push guard

`githooks/pre-push` refuses any push to `develop`, `main` or `master`. Activate it in every checkout of `TLA+` before the first push:

```
git config extensions.worktreeConfig true
git config --worktree core.hooksPath prototypes/use-to-tla/githooks
```

A dry-run push to `develop` is refused, and one to this branch goes through (measured).

The hook also runs the privacy check. It refuses a push when a new commit's message or added line matches `ci/leak.pattern`, and it names the commit and the file.

## Goal

USE is what we transform. The current USE and the ModelValidator are not the reference.

For each notion TLA+ needs, answer three questions:

1. Can the USE language express it, and if not, what must be added?
2. Can the USE checker execute it, and if not, what must be added?
3. What does the addition cost, and what stays out of reach?

Fidelity is then judged against the transformed USE, whose semantics we define on purpose. It is also judged against a reference that does not depend on USE: the same probe written by hand in TLA+ or PlusCal.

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

## Phase D: build the notation and the `Split` stage, done

It changes the fork of USE itself, in the use4llm repository. Each unit goes to its own agent, and the lead checks it before giving out the next. Criteria numbers refer to `analysis/notation.md`.

A unit that changes USE follows the `use-mode` skill, playbooks `fix.md` and `use-change.md`, with its `*-use` briefs. For phase D, the verification skills were:

- `create-verification-skill`: use4llm gets a `verify-use` skill that drives the real USE shell, with a feature map that includes the `label` statement. It is proved end to end before it counts.
- `create-formal-verification-skill`: USE's promise for the label, that a labelled operation ends in the same state as the same operation without labels, gets a check over generated inputs, with a coverage record and a sync commit. It must be shown failing on a broken variant.

Scope, set by the owner. This work changes USE and the prototype only. It does not maintain the other plugins: Filmstrip is not convincing, and the TLA+ work may replace it. The prototype stays light. Units D2 to D4 change the prototype's translator and go to one agent each, checked by the lead against the phase B and phase C numbers.

A first D1 attempt gave tests and code to one agent. It was stopped, and its commit is set aside, unused.

- [x] D1. The `label` statement in the fork: grammar, AST node, `MLabelledStatement`, a test, and a runnable USE. Criteria 1 and 2. In use4llm#25, with the three roles. The lead's run of the 9 hidden checks gives ALL PASS. The `verify-use` skill proves itself with a control that must fail. `verify-label-transparency` passes on 30 seeds in the lead's run, and fails on two broken variants of `MLabelledStatement.execute`
- [x] D2. The `Split` stage on straight-line bodies and `calls C::o N`. The labelled `birth` matches phase B's target. Criteria 3, 4 and 5. The lead's rerun of `analysis/phase-d/run-d2.sh`: 0 refusals. TLC finds the violation at depth 7, with 257 distinct states in the full graph, as in phase B. The replay agrees on 9 of 9 states and 6 of 6 verdicts. Without the label, no error in 45 states. Two runs give identical files. One difference from the target is left: the generated entry keeps `target.isDefined()` as its own precondition
- [x] D3. Loops, `if` across a split, postconditions with `@pre`, and `reuse`, on `incBy`. Criterion 6. The lead's rerun of `analysis/phase-d/run-d3.sh`: TLC reports `incBy`'s `added` postcondition violated, and the replay agrees on 11 of 11 states. `bump`, with a label inside an `if`, replays 8 of 8 states. With `reuse`, one record starts a second call after the first reaches `done`. `run-d2.sh` still passes
- [x] D4. Quiescent invariants and the refinement property. Criterion 7. D4a: the lead's rerun of `analysis/phase-d/run-d4a.sh` shows an invariant broken mid-call reported without `@tla(at="quiescent")` (3 states), no error with it (14 states), and a call that ends broken still reported; the fork loads the annotation unchanged. D4b: the lead's rerun of `run-d4b.sh` shows `Refines` violated for the racy `birth` (179 states, 6-state trace, replay 8 of 8), no error for the version that computes `free` in `write` (45 states), and a broken atomic spec caught. Limits: the counterexample is a race on the precondition `unborn`, not on `free`; the fixed `birth` is a single segment, so no call with two or more segments is yet shown refining

## Phases E to G: a model that carries the whole spec, done

The owner asked to move from the phase D proof of concept toward a USE model that carries all the information of a TLA+ spec. `analysis/coverage.tsv` measures it, one row per notion of `gaps.md`, from committed evidence only; `analysis/coverage.py` checks every evidence path and prints the score. Each unit went to one agent and was checked by the lead's rerun of its script.

- [x] E0. The coverage matrix and its checker. A missing evidence path makes the checker fail (the lead's negative test). Score 25.0 of 56 at the start
- [x] E1. Fairness and temporal properties as annotations: `fair="weak|strong"` on an operation, `property="always|eventually|infinitelyOften"` and `leadsTo="q"` on a Boolean query, never an `inv`, so USE's `check` answers do not change. The lead's rerun of `analysis/phase-e/run-e1.sh`: the generated spec and a hand-written spec give the same verdict in every case, with and without fairness, and on a control
- [x] E2. The whole settings file as `@tla(...)` annotations on the element each directive is about; the file is optional. The lead's rerun of `run-e2.sh`: 13 model pairs give 28 byte-identical files, 3 of 3 conflicts refused, USE's transcripts unchanged on 10 models
- [x] E3. `tlaops` no longer writes nothing in silence when USE runs from another folder, and `init="C::op"` derives `Init` from a SOIL operation. The lead's rerun of `run-e3.sh`: 1 initial state, equal to USE's run of the same operation, a control caught, 4 of 4 refusals with a message
- [x] F1, F2. `Split` keeps the meaning of one call over 30 generated bodies with loops, labels in branches, nested loops and repeated `@pre`; a broken `Split` differs on 24 of 30. F2 fixed a crash on a repeated `e@pre`. The lead's rerun of `analysis/phase-f/split-check.sh`
- [x] G1, G2. A locked transfer between two accounts, two callers, written once in USE with no settings file, judged by a hand-written PlusCal spec: the same 15 abstract states, the racy variant loses a debit in both and replays 10 of 10 states in USE, liveness fails in both without fairness. G2 fixed the one silent gap G1 found: `fair` on a labelled operation was dropped; it now gives per-caller fairness, as PlusCal's `fair process` does, and no part of the spec is patched by hand. The lead's rerun of `analysis/phase-g/run-g1.sh`

## Proof-of-concept verdict

The hypothesis holds for the scope measured: a transformed USE model can carry the information a TLA+ spec needs, the spec is generated from it, and each generated verdict is judged by an independent reference, a hand-written spec or a replay in USE.

- One change to USE's language (the `label` statement, phase D1, with the three roles and both verification skills). Every other notion is an annotation that USE type-checks and ignores, so USE's own answers do not change.
- What stays out of reach without more changes to USE's language: an `await` inside a body (today only a precondition at a call's entry is a guard), a choice statement for non-determinism inside a body, processes as a language construct rather than reused call records, and a frame for contract-only operations. `analysis/coverage.tsv` lists every partial cell with what is missing.
- Known limits: fairness of the environment's own steps (`step new`) cannot be stated; the refinement check covers bodies that write objects in one segment only; the checks are bounded by TLC's finite pools and domains.

## Toward a USE that contains TLA+'s modeling subset

The owner widened the goal: a USE language that contains TLA+'s modeling subset, so a spec at the full modeling power of TLA+ and PlusCal compiles from a USE model. The 14 notions of `gaps.md` were our own list. The measure is now `analysis/tla-inventory/`: 91 modeling constructs extracted from `tla2tools.jar` itself (81 in scope), each with who judges it (USE's checker on a state or a step, TLC on all states or infinite behaviours, or both), whether it is written in the model and reaches the spec (settled by `probe.sh`), and whether USE evaluates it. The ModelValidator is out of this measure. A construct is complete when each side it needs holds. `analysis/roadmap.md` is the plan from there.

- [x] I1 to I4. The inventory, its rescoring by runs, the roadmap, and the split by judge. 49 of 81 constructs complete at the start
- [x] Phase 1 of the roadmap, S1 to S6, translator only, no change to USE. Each unit's script asserts that its probes flip to generated, that a hand-written TLA+ or PlusCal judge agrees with the generated spec and with USE, and that a broken variant of the new rule fails. The lead reran each unit's script, then the whole set on the final head
  - S1, sequence operators: `Tail`, `\o`, `SubSeq`, `SortSeq` (stable, Integer keys)
  - S2, tuples as records, tuple sets as record sets; `product` gives a record set, not `\X`, because USE's product holds tuples
  - S3, `flatten` as `UNION`, `pow(...).floor()` and `.round()` as an Integer power with `0^0 = 1` as in USE, Bag literals
  - S4, a call to an unlabelled operation inlined like a PlusCal macro; recursive, overridden, labelled or result-returning callees are refused with a message
  - S5, `actionConstraint`, `checkDeadlock`, `view` and `angle` annotations for TLC; a view or an action constraint next to a liveness property is refused, because TLC is unsound there
  - S6, real-time bounds as a clock attribute, a tick operation and an invariant
- Complete after phase 1: 64 of 81 (79%). Left: the 14 constructs USE's checker should evaluate and does not (constants and `assume`, `SUBSET`, function values and function sets, `assert`, `either`, `with`, `await`, `goto`, processes and `INSTANCE`), plus `ENABLED`, `CHOOSE` over a set and procedures. Each needs a change to USE with the three roles: units U1 to U9 of the roadmap
- [x] Phase 2, U3a: the SOIL statement `assert cond [, 'msg']` in USE, built on the fork's `develop` with the three roles (spec on Opus with a tried diff, failing tests and hidden checks on Sonnet, code on Haiku from the spec and tests only), then merged into the fork's `TLA+`. A false or undefined assert fails like a navigation on an undefined object: an error, the call popped, the whole command undone. The lead reran the hidden checks, the use-core suite, the label transparency check, the new verify-use journeys and the new `verify-assert-transparency` check (100 seeds, 577 calls failing on an assert, two broken variants fail). The translator writes it as TLC `Assert`; `run-u3a.sh` shows USE, the generated spec and a PlusCal judge stop on the same call, and a translator that drops the assert misses it. Complete: 66 of 81
- [x] Phase 2, U1: `Set(T)->powerset()` in USE, TLA+'s `SUBSET`, with the three roles on the fork's `develop`, merged into the fork's `TLA+`. It is refused on Bag, Sequence and OrderedSet, and refused with an explicit error above 16 elements. The lead reran the 6 hidden checks, the use-core suite, `verify-use` (9 journeys) and the new `verify-powerset` check (128 sets, 2187 subsets; a variant that drops the empty set fails). The translator writes `SUBSET`, with a TLC `Assert` above 16 elements so TLC never gives a verdict USE refuses; `run-u1.sh` shows USE and a hand-written judge agree and a translator that drops the empty set fails. Complete: 67 of 81
- [x] Phase 2, U2: model constants and `assume` in USE, TLA+'s `CONSTANTS` and `ASSUME`, with the three roles on the fork's `develop`, merged into the fork's `TLA+`. A model declares `constants N : Integer, K : Set(Integer)` and `assume Name: expr`. The shell command `constants N = 3, K = Set{1,2}` gives every value once, and a false assume is refused by name. An assignment to a constant is a compile error. The lead reran the 8 hidden checks, the use-core suite and `verify-use` with two new journeys. The lead then reran the stale `verify-assert-transparency` check (100 seeds) and moved its sync commit. The new `verify-constants` check covers 128 cases, and two broken variants fail it. The translator writes `CONSTANTS` and `ASSUME`, with the values of the session's `constants` command in the cfg. `run-u2.sh` shows that USE, the generated spec and a hand-written judge agree. A translator that drops the `ASSUME` fails it. Complete: 69 of 81
- [x] Phase 2, U3b: `goto L` in USE, PlusCal's `goto`, with the three roles on a branch from the fork's `TLA+`, merged into it (d1a667a). The lead reran the 5 hidden checks (5 of 5) and restored the LF endings of one file the tried diff had converted. `verify-use` has a goto journey, and the new `verify-goto` check covers 7352 cases and fails on two broken variants. The translator writes the jump through `Split`; `run-u3b.sh` shows that USE, the generated spec and a hand-written PlusCal judge agree, and a translator that drops the goto fails it. Complete: 70 of 81
- [x] Fix kapp667/use4llm-plugins#193: a body that starts with a label can jump back to it, or the translator refuses it. Fixed, not refused. When a jump returns to the label that starts the body, `Split` gives the entry a segment of its own with that label's code. The label keeps its segment, which gets a `call` step. Other bodies split as before. U3b's refusal of a goto to that label is removed. `phase-s/run-193.sh` exits 0 on `i193/entry.use`, whose body opens with a labelled while and ends with a goto back to that label. USE ends the call at n = k = 4. The generated spec and the PlusCal judge reach the same six states of (n, k) and end the call at the same state. With deadlock checking on, the generated spec deadlocks only after the call ends. The probe `op_while_labelled` now has `Step_call_COp_while_labelledCall_op_while_labelled_lw`. A mutant with the old behaviour reaches only two states, TLC reports no error on it, and it fails the comparison. `ci/tla-ci.sh` prints `ALL TLA CHECKS PASS`. Complete: 70 of 81
- [x] Minimal `await` slice: USE stops a body at `await` and resumes it, judged by a PlusCal probe. USE's side is in the fork at d9df17f: `await c` as a top-level statement of an operation body and the shell command `resume N`. `Split` starts a segment at each top-level `await` and writes `c` as a precondition of that segment's step. Before, the translator refused the step with `statement MAwaitStatement`. `phase-s/run-await.sh` runs 3281 schedules of 8 actions in one USE run. USE, the generated spec and a hand-written PlusCal judge reach the same 12 states of (n, started, got). Without the producer, TLC reports a deadlock in both specs and USE keeps both consumers blocked. A translator that drops the guard reaches n = -1 and fails the comparison. Probe `await:take_Wait` replaces `noform:await`. `ci/tla-ci.sh` prints `ALL TLA CHECKS PASS`. Complete: 71 of 81
- [x] Phase 2, U8: `await` at any depth of one operation body. USE's side is in the fork's `TLA+` at 03dbaef, built with the three roles. An `await` stands in a branch of an if, in a while body or in a nested block. It is a compile error in a `for`. A false await stops the call at it, and `resume N` runs on from just after it, so an enclosing `while` re-tests its condition. `write` records each `resume N` that ran, and a call that blocks inside another call stays an error. `Split` writes every await as a segment of its own, as PlusCal with a label before it, and names the while and the statement after an if that PlusCal would need a label on. It refuses an await inside a nested block with a message. `phase-s/run-u8.sh` shows that USE, the generated spec and hand-written PlusCal judges reach the same 13 states of a consumer that loops on an await, and the same 6 states of an await in an if branch. A while body that skips the new test of its condition and an await that guards nothing each fail the comparison. Complete stays 71 of 81
- [x] Phase 2, U9: `process`, `procedure`, refinement map (U9a, U9b and U9c below, each ticked with its run script)
  - [x] U9a: `process` and `fair process` translate from the native declaration (`run-u9a.sh`, U9a OK)
  - [x] U9b: a call to a labelled operation inside a process step translates as a PlusCal procedure (`run-u9b.sh`: USE, the generated spec and the judges reach the same 39 and 19 states, U9b OK)
  - [x] U9c: the model's `refines atomic` and its maps translate as `INSTANCE ... WITH` and `PROPERTY Refines` (`run-u9c.sh`: TLC and USE give the judges' verdicts on the lock with and without the map and on the race, U9c OK)
- [x] Phase 2, U4: `either`, `with`, deterministic `any`
  - [x] U4a: `either` and `with` in a process step translate as a union of branches and a union over the range (`run-u4a.sh`: USE, the generated spec and the PlusCal judge reach the same 7 and 3 states, U4a OK)
  - [x] U4b: `any` on a Set or a Bag translates as a `CHOOSE` on exactly one match, `Undef` on none, and an explicit TLC error on several (`run-u4b.sh`: USE, the generated spec and the judge reach the same 8 states, an empty match gives `Undef` on both sides, U4b OK)
- [x] Phase 2, U7: `enabled`
  - [x] U7: `p.oclIsEnabled()` in an invariant translates as `ENABLED` of the step action of process `p` (`run-u7.sh`: USE, the generated spec and the PlusCal judge give the same values in the same 9 states, U7 OK)
- [x] Phase 2, U5 then U6: `Map` and the function set quantifier (U6: `analysis/phase-s/run-u6.sh` exits 0, complete 80 of 81)
  - [x] U5: a `Map(K, V)` attribute, its literal, `get`, `keys` and `put` translate as a TLA+ function, with `put` as `(k :> v) @@ m` (`run-u5.sh`: USE, the generated spec and the judge reach the same 12 values in 12 distinct states, `get` on a missing key is undefined and `Undef`, U5 OK)
- Found on the way and not fixed: USE has no Integer power, so a bare `pow` is refused; a TLC run whose initial states are empty reports "No error has been found" (measured on a hand-written spec), a gap to weigh once the TLA+ plugin exists

## Measurements so far

- USE 7.5 refuses `!openter` on an operation with a SOIL body (measured).
- For a contract-only operation, two calls opened one inside the other work, and a crossing order is refused (measured).
- USE 7.5 still pops a call after a failed `opexit`. This is use4llm#6, fixed on the fork's `develop` (measured).
