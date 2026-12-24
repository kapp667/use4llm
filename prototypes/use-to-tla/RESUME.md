# Resume the TLA+ work in a fresh container

Read this file after `TLA-PROTOCOL.md` and the last rows of `tla-protocol-log.tsv`. Those files
hold the plan, the ticked steps and every decision. This file holds what a new session needs
to run the work again.

## What a pass of the TLA+ plugin means

The plugin gives USE's verdict or an explicit refusal for every form that its checks cover. One false pass is known: a process statement that USE cannot run only disables its step (issue #341). Issues #320, #321, #375 and #376 hold the other known findings, and each of them ends with an explicit outcome. The order of the next units is in the last `replan` row of `p2p/tla-plugin/decisions.tsv`.

## P13 Bazel prototype (2026-12-11), result ready

The plan's section P13 holds the question, the four experiments and the cost to measure. The log rows of 2026-12-11 hold the owner's decisions.

- Every change reaches `TLA+` through a PR whose `verdict` check is green. The ruleset `TLA+ verdict` targets the default branch and `refs/heads/TLA+`, requires `verdict`, blocks deletion and force-push, and has no bypass. A direct push is refused.
- The prototype runs on the branch `claude/p13-bazel-proto-1796995065`, cut from `TLA+`. It is never merged. Once pushed, it gets a draft PR to `TLA+` titled "do not merge", closed without merge once the P13 result PR merges. The branch stays.
- The environment "use4llm TLA+" allows `releases.bazel.build`, `bcr.bazel.build`, `mirror.bazel.build` and `repo.gradle.org` for Bazel. A legitimate, safe host that the work needs and the proxy refuses is proposed at once as an addition to the environment. `cdn.azul.com` is not allowed, so the prototype uses the local JDK 21.
- The prototype is pushed and shown by draft PR #149, marked "do not merge". Each grammar declares its own `.gpart` parts. The plan's section "P13 result" gives the four verdicts, the cost, the recommendation and the proposed gate placement.
- The owner chose to run the two prototype steps of the recommendation first. They run on `claude/p13-bazel-gap-1796998461` and `claude/p13-bazel-chunks-1796998461`, cut from the prototype branch. Their commits go onto the prototype branch, and their results into the plan's section "P13 result".
- Both steps passed. Their commits are on the prototype branch, and the plan's section "P13 result" gives their results and the conditions a migration must meet.
- Owner decision of 2026-12-11: migrate the whole build to Bazel in one wave, with the four conditions as checks. Generate from the Maven model whatever an algorithm can derive.
- Next: the migration follows `plugins/docs/bazel-migration/plan.md`. Its progress table and `run/decisions.tsv` hold the state of each unit. U1 to U7 are merged into `TLA+` (merge commit 386d9690, PR #186). U8 is merged (PR #191). U9 is merged (PR #197) and the strict Java deps unit SD is merged (PR #201, issue #196). U10 is merged (PR #203). After the U10 merge, the CI runs that `run/evidence/u9-ci-runs.txt` still lists as pending (the `full.yml` push run, the `release.yml` dry run, the nightly run, the cache-hit rerun and the read-probe run) are recorded on the merge commit. The owner closes PR #149 without merge. Issues #190, #192, #193, #194, #199 and #200 stay open. Each existing gate keeps its current level. A gate the migration adds and places off the PR level goes to the owner with its measured cost. #149 is closed without merge when the migration starts, and its branch stays.

## P12 CI run (2026-12-11), closed

P12 is closed. No PR to `TLA+` is open, and no CI issue of the fork is open. Each fixed CI bug has a CI check that fails when it comes back.

- Merged: #129 (F3), #131 (F2), #132 (F1), #133 (D3), #134 (D1), #135 (F5), #137 (verify-build skill), #138 (D2), #139 (F6c), #143 (D4), #145 (T119), #146 (records), #142 (F6b), #141 (F6a).
- #141 added three checks after the Maven build: no file changed outside `target/`, no USE preferences under `~/.java` and no leftover in `/tmp`, and a report for every test class. On its first runs the writes check found three launchers that still wrote `~/.java`: two Python launchers of the TLA+ plugin checks, and `ShellIT` of use-gui, whose child shells did not get the `userRoot` of the Failsafe JVM. #141 fixed all three.
- Issue #144, which `full.yml` opens when a push run fails, is closed: every push run since deca955a passed.
- Owner decision of 2026-12-11: P12 takes no more work that belongs to P13. Reusing test results across runs, and new rows in `ci/check-map.tsv` for CI files, are P13 questions.
- Inputs for P13, measured on the #141 runs: a full PR build takes 24 to 38 minutes. The ModelValidator oracle takes about 9 minutes. The TLA+ plugin checks took 18 minutes on one run and about 2 minutes on others, probably because the store of passed chunks of the steps check was not restored. A CI file that no row of `ci/check-map.tsv` names selects every check, so a CI-only PR runs the whole build.
- Left for the owner: the seven `system`-scope dependencies of the ModelValidator POM (frozen, not changed); the P12.14 Perf box, to be measured on an idle runner; the old `/tmp/tlc-*` folders of the container.
- Next: P13, started on 2026-12-11. See the section above.

## Monorepo migration (2026-12-10)

The plan is `plugins/docs/monorepo-migration-plan.md`. Its boxes hold the evidence of each step.
`plugins/docs/ci-map/p12-ci-runs.tsv` lists each merged P12 PR with the green CI run of its
head, plus the probe runs. An agent that closes a P12 section ticks from it the boxes of earlier
sections that waited only on CI.

- P1 to P10 are merged into `TLA+` of kapp667/use4llm.
- P11 is done: the owner archived kapp667/use4llm-plugins, and everything lives in kapp667/use4llm
  (log row 2026-12-11T17:00:00Z).
- P12 merged: P12.0 to P12.6, P12.8, P12.10 and P12.13. `verdict` counts the Failsafe reports of
  6 modules, the TLA+ plugin's 327 tests included.
- P12 next, in order: P12.7 after P12.6, P12.9 after P12.8, then P12.11, P12.12 and P12.14.
  P12.14, set by the owner, makes the TLA+ plugin build incremental and idempotent, and starts
  with a pstack `architect` analysis. No P12 PR changes the build to suit Maven 4; P13 decides.
- Each P12 PR follows a common brief: one section of the plan, a worktree from a fresh
  `origin/TLA+`, local checks with `./mvnw -o`, planted faults, ticked boxes with evidence, and
  GitHub CI as the gate. The TLA+ plugin units cost the most: P12.5 about $7 and P12.6 about $10.
- Open issues for the next `pr.yml` PR: #103 (`verdict` fails on a run that a newer run
  cancelled) and #107 (`maven4-compat` has no Maven cache). For P12.11: #105 (build output
  under `plugins/` is not git-ignored). Also #102 (`drive.sh` treats a missing USE home as a
  failed journey) and #94 (two plugins that Maven 4 will not support, for P13).
- The owner sets `verdict` as the required status of `TLA+` in its branch protection.

## Where the work stands (2026-12-09)

- `python3 -I analysis/tla-inventory/coverage.py` prints how many constructs are complete. Each
  closed unit has its box in `TLA-PROTOCOL.md` and its records under `units/`.
- Every unit of `analysis/roadmap.md` is closed. What comes next is the owner's decision.
- The move from this prototype to the production plugin follows the playbook
  `.claude/skills/prototype-to-production/playbook.md`. The `verify-prototype-to-production`
  skill checks the run. The translator's code is throwaway. The changes to USE stay.
- The run of that playbook on this prototype lives in `p2p/tla-plugin/`. Read its `decisions.tsv`
  (the run's one decision log), `briefs/common.md` (the shared rules) and
  `skills-map.md` first. Steps 1 to 5 are closed: the verdict is partial, the owner consented to
  the proved scope with explicit refusals, 16 changes to USE stay, 114 of 182 judges cross, and
  the handover holds 74 public claims and an inventory. The hidden claims live only in the lead's
  scratch folder (issue #232). The production code goes in `plugins/TlaPlugin/`. Production agents work
  in a sparse worktree without `prototypes/use-to-tla/translator/`, and the lead runs
  `check-run.py` from a full checkout (issue #237). The production shape is `p2p/tla-plugin/shape.md`; its open points are issues kapp667/use4llm-plugins#239, kapp667/use4llm-plugins#241 and kapp667/use4llm-plugins#242. Step 6 is closed: the unit plan is `p2p/tla-plugin/plan.md`, 13 units, checked by `plan-check.py`. Step 7 has started: unit U1 (scaffold) is closed, with `plugins/TlaPlugin/gate.sh` as the plugin's gate, the skills `verify-tla-plugin` and `verify-tla-plugin-pipeline`, and its records in `prototypes/use-to-tla/units/plugin-U1/`. Unit U2 (self-model) is closed: `plugins/TlaPlugin/model/tla-plugin.use` is the one source of the plugin's structure, with the skill `verify-tla-plugin-model`, and its records are in `prototypes/use-to-tla/units/plugin-U2/`. Unit U3 (settings steps) is closed: the plugin lowers constants, assumes, attributes, SOIL step bodies and invariants, with the skill `verify-tla-plugin-steps`, and its records are in `prototypes/use-to-tla/units/plugin-U3/`. The guard unit is closed: the self-model declares each component's effects and the shell's entries, the build turns them into ArchUnit rules and runs Error Prone and Checkstyle, CI replays each plugin verification skill and fails a skill behind its covered code, and its records are in `prototypes/use-to-tla/units/plugin-Guards/`. use-mode now extends pstack: `SKILL.md` is a router to `playbooks/` and `reference/` (PR 277). `.claude/hooks/pstack-acts.py` refuses four measured agent mistakes, such as an `Agent` call with no `effort` (PR 279); its refusal is checked by `test-pstack-acts.sh`. A closed unit publishes only its hidden checks, its Markdown evidence and the evidence files its decision log cites (PR 281). The steps check judges only the chunks whose verdict inputs changed, and starts each TLC JVM with C1 only and a class archive (PRs 283 and 284): the whole scope takes about 15 minutes in CI, and a change that leaves the generated specs equal judges 2 of 14 chunks. Issue #282 is open: the steps check accepts any TLC `Assert` for a USE `error` case. Unit U4 (fairness and liveness) is closed: the plugin lowers `fair`, `angle` and temporal properties and reports `PropertyViolated`, with the skill `verify-tla-plugin-liveness`, and its records are in `prototypes/use-to-tla/units/plugin-U4/`. Unit U5 (labelled bodies and await) is closed: the plugin cuts the body of a `ConcurrentCalls` operation into steps with a program counter per call record and lowers labels, `goto`, a labelled `while` and `await`, with the skill `verify-tla-plugin-labels`, and its records are in `prototypes/use-to-tla/units/plugin-U5/`. Build unit B1 is closed: the skill `verify-build-orchestration` checks the Bazel build against the official Bazel documentation and replaces `verify-build`, the JUnit runner honors `--test_filter` and test sharding, and each TlaPlugin test class has a size that fits its measured time. Unit U6 (processes) is closed: the plugin lowers a `process` operation to TLA+ processes with a program counter per process, process fairness and a terminating stutter, with the skill `verify-tla-plugin-process`, and its records are in `prototypes/use-to-tla/units/plugin-U6/`. The USE fix that U6 needed (a resumed held call keeps its postconditions, fork#38 and fork#39) has its records in `prototypes/use-to-tla/units/use-U6pre/`. `ProcessClaimsTest` is sized medium and runs in 26 s, which `verify-build-orchestration` warns about. Unit U7 (choice) is closed: the plugin lowers `either` and `with` in a process step, with the `await` that opens a branch or a body, and `any` as `AnyOf`, and refuses a choice outside a process step, with the skill `verify-tla-plugin-process` extended to choices, and its records are in `prototypes/use-to-tla/units/plugin-U7/`. `ProcessClaimsTest` is still sized medium and runs in 26 s, which `verify-build-orchestration` warns about. Unit U8 (procedures) is closed: the plugin lowers a procedure call in a process step with a stack of return points and a frame per procedure, and refuses a recursive procedure, a procedure with a result, a tail call and a procedure call inside an `either` branch or a `with` body, with the skill `verify-tla-plugin-process` extended to procedure calls, and its records are in `prototypes/use-to-tla/units/plugin-U8/`. Unit U9 (refinement) is closed: the plugin lowers a `refines atomic` map to `PROPERTY Refines` through an atomic module and an `Abs` instance, and refuses a settings step, a call record, a creation step and a process body that is not straight under it, with the skill `verify-tla-plugin-refines`, and its records are in `prototypes/use-to-tla/units/plugin-U9/`. Unit U10 (ENABLED) is closed: the plugin lowers `oclIsEnabled()` in an invariant to `ENABLED` of the receiver's process action, and refuses it elsewhere, with the skill `verify-tla-plugin-process` extended to two lock toys, and its records are in `prototypes/use-to-tla/units/plugin-U10/`. Unit U11 (scalar and set expressions) is closed: the plugin lowers the standard OCL operations, writes a query as a `RECURSIVE` operator that takes its state, and computes `div` and `mod` through `UseDiv` and `UseMod`, with the skill `verify-tla-plugin-expr`, and its records are in `prototypes/use-to-tla/units/plugin-U11/`. The self-model's spec moved to the new unit U13a. Unit U12 (collections and limits) is closed: the plugin lowers sequences, tuples, bags, maps, `flatten` of a Set of Sets, Sequences or Bags (`flatten` of a Sequence of Sequences is still refused, issue #254), `powerset`, `functions` and the parameters of a settings step, and `powerset()` and `functions()` give USE's own limit message, with `verify-tla-plugin-expr` extended and the journeys `map-checked` and `powerset-limit`, and its records are in `prototypes/use-to-tla/units/plugin-U12/`. The review of U5 to U12 is `docs/proof-chain/tla-plugin-u12-review.md`: it lists every document of the review in reading order. Unit U13a is abandoned. The replanning added units U14 to U18 to `p2p/tla-plugin/plan.md`, each with a prototype phase and a list of the open issues it takes in passing. Unit U14 (every verdict states what it covers) is closed: every pass of `tla -check` prints one scope line with the actions of `Next`, the operations left alone, the invariants and properties checked and TLC's distinct and initial counts, and a run in which TLC explored only the initial states is refused with `ONLY_INITIAL_STATES` (#256). The corpus runner `docs/proof-chain/metrics/corpus.py` measures this on 44 models: runs that exit 0 with no scope line go from 3 to 0. Unit U15 (one exit status per outcome, and a verdict file) is closed: under `-q`, a pass or a generation exits 0, a USE or internal error 2, a refusal 4, `TLC_TIMEOUT` 5 and each TLC verdict its own code from 10 to 14, with 3 reserved for the partial pass of U16. Every run writes `tla-verdict.json` in the output folder, except a usage error and a run whose folder cannot be written. A usage error deletes a stale verdict file. USE gains `Log.error(String,int)` and the `-q` exit rule (#232). On the 44 corpus models, runs whose outcome a CI job reads with no console text go from 0 to 44. Its records are in `prototypes/use-to-tla/units/plugin-U14/`, and its open findings are issues #267 and #268. Unit U16 (a verdict on the translated slice) is closed: every element of a model gets one status (translated, omitted, or removed with its refusal code or the element it depends on), a run that checked less than the model is a partial pass with exit 3, and a slice with nothing left to check is the refusal `EMPTY_SLICE`. Corpus rows that reach TLC go from 3 to 37 of 44, and every verdict file lists every element's status. No corpus step survives the slice, because every corpus step has a parameter with no domain. Its records are in `prototypes/use-to-tla/units/plugin-U16/`, and its open findings are issues #274 to #280. Unit U18a (operation parameters) is closed: a Boolean parameter of a settings step with no setting ranges over `{FALSE, TRUE}` and `Undef`, a step with a parameter is a step operator whose edges carry their arguments in declaration order, and `verify-tla-plugin-slice` replays each edge in USE with those arguments. Corpus steps go from 9 to 19, actions that label an edge from 0 to 5, and the self-model explores 330 distinct states with `partial_pass`. Its records are in `prototypes/use-to-tla/units/plugin-U18a/`, and its open findings are issues #293 to #295. No shared outcome type is planned: issue #292 records why and the point fixes that replace it, which wait until U17 merges. U17 (postconditions on TLC's traces) did not start: its prototype found that none of the 8 corpus operations with a body and a postcondition would reach TLC without the postcondition, because object parameters, objects in the initial state, enumeration types and two expressions also remove them, so 0 of 93 postconditions can get a verdict. U17 reopens with a new prototype phase once that check leaves one of the 8 on a TLC edge. The fix of #275 is closed: every run of `tla` ends with an outcome, its exit status and a verdict file, whatever a component throws; its records are in `prototypes/use-to-tla/units/plugin-I275/`, and its open findings are issues #299 and #300. The owner changed the measure of U18 and U17 to 4 to 6 target models in the extended USE language, each with a hand-written TLA+ reference (`p2p/tla-plugin/plan.md`, "Measure on target models"). The fixes of #305 (an invariant with a named context variable passed although USE finds it violated) and #299 (exponential spec size) are closed, with their records in `prototypes/use-to-tla/units/plugin-I305/` and `prototypes/use-to-tla/units/plugin-I299/`. The prototype of U18b measured the six target models: none of their 37 called operations reaches TLC, and `twophase` reaches its full reference verdict with nine constructs (`p2p/tla-plugin/plan.md`, U18b). The target models are not in the repository yet: U18b's first build commit adds them. Next: the class of the other false passes (#308, #309 and #311), then the build of U18b, then U17 on the target models.
- The full `ci/tla-ci.sh` run writes about 3.5 GB of step output. In a container with a small
  disk allowance, delete each step's output folder once it passes.
- Each unit's close adds its row or line to the root `README.md`, and `ci/readme-units.py`
  fails while a folder under `units/` has no mention there.
- The owner reads the work in French. Everything committed is in English.

## Branches

| Repository | Branch | Holds |
| --- | --- | --- |
| kapp667/use4llm (the fork) | `TLA+` | USE, the bundled plugins under `plugins/`, the prototype, this protocol and the `use-mode` skill |
| kapp667/use4llm-plugins | none | nothing new. The repository is archived and read-only. Its older issues and its releases stay readable |

Each unit comes from a branch built on a fresh `origin/TLA+`, such as `feat-model-constants`.
It is one PR to `TLA+`, even when it changes both USE and a plugin. The branch is merged into
`TLA+` with `--no-ff`. Never rebase or force-push `TLA+`. Take `develop` into it by a merge.
`TLA-PROTOCOL.md`, section "Branches", gives every rule on branches and upstream.

## Set up a container

1. Clone kapp667/use4llm at `TLA+`. Set `USE_FORK` to that checkout.
2. Fetch USE 7.5.0 and the pinned `tla2tools.jar` (release `tla2tools-2.0-2026-11-28` of the
   archived kapp667/use4llm-plugins, whose releases stay downloadable), and check their sha256, as the steps of
   the `tla-prototype` job of `.github/workflows/pr.yml` do. Set `USE_RELEASE` to the unpacked `use-7.5.0` folder and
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

List the open issues of both repositories. The archived kapp667/use4llm-plugins still lists older ones, read-only:

```
for r in use4llm-plugins use4llm; do
	gh api "repos/kapp667/$r/issues?state=open&per_page=100" --paginate \
		--jq '.[] | select(.pull_request == null) | "\(.html_url) \(.title)"'
done
```

## The owner's local setup

These files live in the owner's `~/.claude`, outside any repository. Restore them in a new
container if they are gone: `rules/use-mode.md`, `rules/tla-protocol.md` and
`rules/pstack-models.md`.
