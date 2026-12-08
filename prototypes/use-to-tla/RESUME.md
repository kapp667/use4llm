# Resume the TLA+ work in a fresh container

Read this file after `TLA-PROTOCOL.md` and the last rows of `tla-protocol-log.tsv`. Those files
hold the plan, the ticked steps and every decision. This file holds what a new session needs
to run the work again.

## Where the work stands (2026-12-08)

- Phase 1 (S1 to S6, translator only) and phase 2 units U3a (`assert`), U1 (`powerset`),
  U2 (model constants and `assume`), U3b (`goto`), the fix of #193, the minimal `await` slice
  and U8 (`await` at any depth of one operation body) are closed. 71 of 81 constructs are
  complete; U8 widened a construct that the slice had already counted.
- Each TLA+ unit closes with one blind check by the `tla-reviewer` agent, judged at the level of
  pstack's Prototype playbook. The owner's rule: the check never blocks a unit. Its findings go
  through pstack's Laziness Protocol: a finding that could make the verdict wrong is fixed in
  the unit with the smallest change, every other finding becomes an issue, and no second round
  is required. The first check found three weaknesses (#195, #196, #197), fixed by unit
  `review-1` (`units/review-1/`). Since then a call runs through an `await` that holds, and an
  unlabelled `while` that holds an `await` is refused.
- U9 is split in three units: U9a `process` (closed, `units/u9a-process/`), U9b `procedure`,
  `call` and `return` (closed, `units/u9b-procedure/`), and U9c the refinement map (closed,
  `units/u9c-refines/`). A model-level clause `refines atomic` with `map C::a = ...` lines makes
  USE check each `step p` against the atomic reading of the processes; the translator writes the
  atomic module, `INSTANCE ... WITH` and `PROPERTY Refines`, and refuses settings steps that are
  not process operations under the clause. Inside a
  process step, a call to an operation that holds a label is a PlusCal procedure; the
  translator writes a per-process `stack` of `[pc, procedure]` records and one frame per
  procedure, and refuses recursion, result types and calls that break labelling rules 18 or 19.
  A USE class with one `process` operation is a process set; the shell command `step p` runs
  one PlusCal step; the translator writes `ProcSet` from the instances at Init and refuses a
  step that can create a process and an `await` that does not open its step.
- The `await` slice settled the open question of the widened hypothesis: USE stops a body at a
  top-level `await` and `resume N` continues it, and USE, the generated spec and a hand-written
  PlusCal judge reach the same states (`analysis/phase-s/run-await.sh`).
- U4 is split in two units. U4a `either` and `with` is closed (`units/u4a-either/`): inside a
  process step, `step p n m ...` takes one choice per `either` and `with`, in order, and a `with`
  numbers the elements of its set in the order that `?S` prints. The translator writes a step
  body as the set of its end configurations, `\cup` for `either` and `UNION` over the range for
  `with`. U4b is closed (`units/u4b-choose/`) and changes the translator only: `any` on a Set
  or a Bag is `Undef` with no match, `CHOOSE` with one match, and an explicit TLC `Assert`
  error with several, because USE's `any` and TLC's `CHOOSE` may pick different elements
  (plugins issue 216).
- U7 is closed (`units/u7-enabled/`). USE has `p.oclIsEnabled()` for a process object: TLA+'s
  `ENABLED` of p's step, true when some list of choices runs one step of p on a copy of the
  state. A step that fails and is undone counts as disabled (U7b, after the blind check found
  that the first form, an error, disagreed with the generated spec in silence). The translator
  writes it in an invariant as `ENABLED` of the disjunction of p's label steps and refuses it
  elsewhere. `run-u7.sh` checks USE, the generated spec and the PlusCal judges `Lock.tla`
  (9 states) and `LockFail.tla` (5 states).
- U5 is closed (`units/u5-map/`). USE has `Map(K, V)`, the literal `Map{k |-> v, ...}` and
  `->get`, `->keys` and `->put`. The translator writes a Map attribute as a TLA+ function: a
  literal and `put` as `k :> v` joined by `@@` (never `EXCEPT` alone, which TLC applies to a
  missing key without error), `get` as `IF k \in DOMAIN m THEN m[k] ELSE Undef`, and `keys` as
  `DOMAIN m`. The comprehension `Map{p in S | e}` and the empty map are refused.
- U6 is closed (`units/u6-functions/`). USE has `s->functions(t)`, the set of all total Maps from
  a Set `s` to a Set `t`, used with `->exists`, `->forAll` and `->includes`. It holds at most
  65536 maps and fails with an explicit error past that. The translator writes it as `[s -> t]`
  behind two guards: `Undef` when `s` or `t` holds `Undef`, and an `Assert` failure past the
  bound when `s` is not empty. 80 of 81 constructs are complete.
- Every unit of `analysis/roadmap.md` is closed. What comes next is the owner's decision.
- The move from this prototype to the production plugin follows the playbook
  `.claude/skills/prototype-to-production/playbook.md`. The `verify-prototype-to-production`
  skill checks the run. The translator's code is throwaway. The changes to USE stay.
- The run of that playbook on this prototype lives in `p2p/tla-plugin/`. Read its `decisions.tsv`
  (the run's one decision log), `briefs/common.md` (shared rules and the order of procedures) and
  `skills-map.md` first. Steps 1 to 5 are closed: the verdict is partial, the owner consented to
  the proved scope with explicit refusals, 16 changes to USE stay, 114 of 182 judges cross, and
  the handover holds 74 public claims and an inventory. The hidden claims live only in the lead's
  scratch folder (issue #232). The production code goes in `TlaPlugin/`. Production agents work
  in a sparse worktree without `prototypes/use-to-tla/translator/`, and the lead runs
  `check-run.py` from a full checkout (issue #237). The production shape is `p2p/tla-plugin/shape.md`; its open points are issues #239, #241 and #242. Next: a cleanup of the lead stack (the owner approved deleting finished briefs and retargeting the GitHub hooks to `gh api`), then step 6, the unit plan.
- Before the implementer of a change to USE starts, the lead runs
  `ci/tests-on-tried-diff.sh` on the test commit with the spec's tried diff. Run the shared fork
  only under `ci/forklock`, which is reentrant.
- The owner's rule (2026-12-08): the GitHub CI is the gate of a unit. Push the unit to a
  `claude/<topic>-<ts>` branch, open a draft PR to `TLA+`, and merge it once its CI is green.
  The full `tla-ci.sh` does not run locally.
- The full `ci/tla-ci.sh` run writes about 3.5 GB of step output. In a container with a small
  disk allowance, delete each step's output folder once it passes.
- Each unit's close adds its row or line to the root `README.md`, and `ci/readme-units.py`
  fails while a folder under `units/` has no mention there.
- The owner reads the work in French. Everything committed is in English.

## Branches

| Repository | Branch | Holds |
| --- | --- | --- |
| kapp667/use4llm-plugins | `TLA+` | the prototype, this protocol, use-mode and its briefs |
| kapp667/use4llm (the fork) | `TLA+` | the changes to USE, merged from feature branches built on `TLA+` |

Each unit's changes to USE come from a branch built on a fresh `origin/TLA+` of the fork, such as
`feat-model-constants`. The branch is merged into the fork's `TLA+` with `--no-ff`. Never
rebase or force-push either `TLA+` branch. Take `develop` into them by a merge.

## Set up a container

1. Clone both repositories at `TLA+`. Set `USE_FORK` to the fork's checkout.
2. Fetch USE 7.5.0 and the pinned `tla2tools.jar` (release `tla2tools-2.0-2026-11-28` of this
   repository), and check their sha256, as the steps of
   `.github/workflows/tla.yml` do. Set `USE_RELEASE` to the unpacked `use-7.5.0` folder and
   `TLA2TOOLS` to the jar.
3. Build the fork: `mvn -q -o package -DskipTests` in `USE_FORK` (drop `-o` the first time).
4. Activate the push guard in each checkout, as `TLA-PROTOCOL.md` says under "Push guard".

## Run the checks

- Prototype: `prototypes/use-to-tla/ci/tla-ci.sh <out dir>` prints one line per step and ends
  with `ALL TLA CHECKS PASS`. It takes about 11 minutes.
- Fork: `ci/skill-checks.sh` runs the verification skills, and `ci/verification-sync.sh` prints
  `IN SYNC` or `STALE` per formal skill. `ci/check-role-split.sh` checks that tests and
  production code are in separate commits.

## Unit records

`units/<unit>/` keeps what each phase 2 unit used, with local paths replaced by `$SCRATCH`,
`$FORK`, `$PLUGINS` and `$PSTACK`:

- `briefs/`: the briefs given to the spec writer, the translator agent and the verification
  agent. Copy them for the next unit. The shared rules of a translator unit are in
  `.claude/skills/use-mode/briefs/brief-tla-translator.md`.
- `evidence/`: the spec, the fix plan, the tried diff and the measured outputs.
- `hidden/`: the hidden checks of a closed unit. use-mode says when a hidden check may enter
  the repository.

`units/phase1/briefs/` keeps the phase 1 briefs.

## Measured cost per unit

The cost of a phase 2 unit covers the spec, the tests, the code, the lead's checks, the
verification skills and the translator.

| Unit | Cost |
| --- | --- |
| U3a `assert` | about $10 |
| U1 `powerset` | about $7.5 |
| U2 constants | about $14 (inferred from the budget top-ups), of which $2.6 went to the two final agents (measured) |
| U7 `oclIsEnabled()` | about $22 (measured agent costs plus lead): U7 USE side $6.3, translator $3.0, blind check $1.1, U7b fix of its finding $6.5 |
| U5 `Map` | about $16 (measured agent costs plus lead): spec $3.7, tests $0.8, code $0.03, skills $1.8, translator $3.0, blind check $1.1 |
| U6 `functions` | about $12 (measured agent costs plus lead): spec $2.1, tests $1.05, code $0.05, skills $1.8, translator $2.5, blind check $1.1, fix of its finding $0.5 |

## Open items

- The fix for kapp667/use4llm-plugins#189 (`ci/hygiene.sh` flagged a file already mixed at the
  base) lands on `TLA+` of both repos. On `TLA+`, the fork's `shared` job compares against the
  plugins' `TLA+`.
- kapp667/use4llm-plugins#190: the `tla` command refuses model constants. `tlaops` translates
  them.
- kapp667/use4llm-plugins#191: the probe `calls.use` fails to translate.
- kapp667/use4llm#27 to #31: bugs found in USE and not fixed.

## The owner's local setup

These files live in the owner's `~/.claude`, outside any repository. They are not secret.
Restore them in a new container if they are gone.

- `rules/use-mode.md`: lead the work with the `use-mode` skill. Read it in full before your first
  act and after each compaction. A change to USE's core takes the three roles of use-mode. One
  agent never writes both the tests and the code. Cut the work into small units. Reply in the
  user's language, and commit in English.
- `rules/tla-protocol.md`: after a compaction, read this file and the protocol. The rule also
  restates the branch rules above, and that the ModelValidator is out of scope. It says to open
  an issue for each bug found and not fixed, without asking.
- `rules/pstack-models.md`: one line per pstack role, set to Opus xhigh for code, Opus high for
  judgment, and Opus, Sonnet or the parent model for panels. Fable runs only when the owner
  names it.
- The PR-target hook is now in this repository, in `.claude/hooks/tla-pr-target.py`, and is
  registered in `.claude/settings.json`.
