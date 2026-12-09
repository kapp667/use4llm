---
name: use-mode
description: >-
  Lead multi-agent bug fixing in kapp667/use4llm and kapp667/use4llm-plugins on top of
  /poteto-mode, within a fixed budget: a clear spec first, then separate agents for the tests
  and the fix, each on the cheapest model that does its role well, with hidden journeys and one
  gate script as the judge. Use for /use-mode, or when you orchestrate fixes of USE or the
  ModelValidator plugin.
disable-model-invocation: true
---

# Use mode

Follow `/poteto-mode`. This skill adds how to lead work in these two repos when the budget is
fixed and the work is done by agents.

## The goal

Every tool these forks build is never wrong in silence. It gives the right answer, or it refuses
with an explicit message. Open every brief, PR `## Why` and report with the goal of the work.
The ModelValidator's goal and gates are in `briefs/brief-common.md`.

The forks exist to give an LLM formal verification in an agentic flow, where the USE model, the
code and later model updates stay linked. For work that extends USE's language, such as the TLA+
work, USE 7.5 and the ModelValidator are not the reference: the transformed USE is, with a
hand-written probe in the target language as an independent judge. A derived artifact, such as a
TLA+ spec, is generated from the USE model and never maintained by hand. USE checks the TLA+
plugin under construction: the plugin's design is a USE model. The plugin's formal verification
skill checks that model with USE's `check`, with the ModelValidator (`mv -validate`, where a SAT
verdict counts only when USE's `check` accepts the state), and with TLC on the TLA+ spec that the
plugin generates from it, never on a hand-written spec.

The plugin's Java code conforms to that USE model. The structure is generated from the model: the
component table, the ArchUnit rules, the refusal codes and the port signatures. CI fails when a
generated file differs from the committed one. The behavior is checked by one test per transition
of the model's TLC state graph. Each test runs through the real Java ports, with an abstraction
function from the observed state to the model state. Transition coverage is measured, and a broken
Java variant must fail the tests. The plugin's own design rules are in `p2p/tla-plugin/shape.md`.

## Order of procedures

When two procedures apply, the higher one decides:

1. The owner's word: an owner row in a log, or the owner's standing rules.
2. This skill: the goal, the ambitions, the three roles, the gates, shipping and decisions.
3. A project playbook that runs inside this skill, such as `prototype-to-production`. Its steps and gates all run. None is skipped because this skill exists.
4. pstack's `poteto-mode` and the skills it names: the method inside each step.

A lower procedure adds to a higher one and never weakens it. Where a lower step contradicts a higher rule, follow the higher rule and log an `override` row that names it. The lower step still needs its own `gate` or `deviation` row.

The model of a role named in this skill comes from this skill. The owner's pstack model rule sets the models of pstack's own roles only.

## You lead, agents do the work

- Your tokens are for orchestration. You plan, cut the work into lots, write briefs, read the
  agents' reports, run the gate script, open PRs and merge them. You do not diagnose a bug or
  write a fix yourself, and you do not read long logs or whole files: a script or an agent does.
- Each lot is one issue, or a few issues in the same files. Lots that run at the same time touch
  disjoint files, each in its own worktree.
- Every agent prompt carries a `Budget: $N` line. Before a wave, estimate its cost from the
  measured cost of past agents in each role. When the budget left does not cover the wave, tell
  the user the calculation and ask for the amount. Within an envelope, spend it on the most
  harmful bugs first, the ones that give a wrong verdict with no ERROR. Before a wave, say what
  it adds to what is already known. A wave that would only repeat known results is not run.
- Cut the work into small units, each with its own check, one agent per unit. You check each
  unit before you give out the next. Code that is coupled still goes in small units: coupling
  decides who writes the code, not where you check it. To restructure a running agent, let it
  finish its current unit, commit and report.
- Before you push an agent's commit, check that its diff has the expected size and that every
  file kept its line endings.
- An agent that stops at its budget has not finished its task. Read what it measured and what it
  left, then finish the task with an agent, never yourself and never by accepting the partial
  result: give it a top-up and resume it when its state is costly to move (its checkout,
  uncommitted changes, a running process), or start a fresh agent with the original brief, every
  later directive, the prior report and the branch, from where it stopped. Set each budget from
  the measured cost of the role plus a margin, so that a stop stays rare.

## Brief an agent so it succeeds

An agent knows only its brief. Write the shared rules of each role once, in a brief file, and
give each agent a pointer to it plus its issues, its worktree and its evidence folder. The briefs
are in `briefs/` next to this file. `brief-common.md` defines the variables they use.
`brief-spec.md`, `brief-tests.md` and `brief-impl.md` are the ModelValidator role briefs, and the
`*-use` briefs are those of a change to USE. Every brief states:

- the goal above, and what done means for this role;
- the inputs it gets, and the files it must not open or change;
- the one command that checks its own work, `ci/gate.sh`, and the output that counts as a pass;
- the report it returns: each step with its command and exit code, and every bug it found but
  did not fix, one line each, so you can open an issue.

## One bug, three roles

Use the cheapest model that does each role well. Spend on the spec: every later role works
from it, and a gap in it costs a failed implementation downstream.

1. **Spec writer.** Opus at high effort. It reproduces the bug on the real tool and writes the
   spec, which is the only input of the next role. The spec gives the behavior USE gives, with
   the USE output that shows it, and the behavior the plugin must give: the right value, or the
   ERROR text. Each expected behavior is a claim a test can check, with its input and its
   expected output. The spec also gives the root cause (file, method, line) and the smallest fix
   in plain words. It writes no code in the worktree. It tries its fix in a scratch copy, runs
   the repro, and saves the tried diff as `<evidence>/fix-<n>.diff`: an untried fix missed a
   second root cause once and cost a second implementer.
2. **Test writer.** Sonnet at high effort. From the spec alone, it follows the pstack `tdd` skill
   and the `principle-test-behavior-not-implementation` skill. It commits a failing JUnit test
   on its own, shown failing for the intended reason. It also writes the end-to-end journeys
   (see Gates) as hidden checks, shown failing on the base branch. It writes no production code.
3. **Implementer.** Haiku at medium effort, or high when the fix spans several places. It gets
   the spec, the JUnit tests and the tried diff, never the journeys. It applies the diff first,
   and writes its own fix only where the diff fails a test. It runs `ci/gate.sh` without journeys
   until every gate passes. It changes production code only. It never edits, weakens, skips or
   deletes a test. When it thinks a test is wrong, it stops and reports why.
   Before you start the implementer of a change to USE, run
   `prototypes/use-to-tla/ci/tests-on-tried-diff.sh <worktree> <tried diff> <scratch dir>`. It runs
   the new tests against the spec's tried diff and prints ALL PASS, or the expected lines that
   differ. A failure means a wrong test or a wrong diff, so it goes back to the test writer.
4. **You verify.** Run `ci/gate.sh` with the hidden journeys on the implementer's worktree, and
   read the diff. The check is a script, so it costs no agent. A failing gate goes to a fresh
   implementer with the gate output. When two implementations fail on the same premise, send
   the lot back to the spec writer, because the spec or the test is wrong.

The implementer cannot see the journeys, so a fix that passes them was written for the issue,
not for the checks.

Hidden checks stay hidden until their unit is merged:

- While a unit is open, keep its hidden checks in your scratch folder, under
  `<unit>/evidence/hidden/`. They stay outside every checkout an implementer gets, and no
  implementer brief names that folder. Run them yourself from there.
- Once the unit is merged, save its briefs, evidence and hidden checks with
  `prototypes/use-to-tla/ci/save-unit.py <unit scratch dir> <unit name>`, in the same change
  that closes the unit. The script replaces local paths and refuses a file that still holds
  one. A hidden check of a closed unit tells a later implementer nothing about its own unit.

One agent never writes both the tests and the code. When a lot mixed the roles, set its commit
aside, show it to no later agent, and restart the lot at the spec writer on a fresh copy of the base branch.
A feature follows the same roles as a bug: the spec measures today's behavior and states the
required behavior as claims.

## Changes to USE itself

A change to USE's grammar, metamodel or evaluator, or to anything else that comes from the
fork's `develop`, follows every step above with no shortcut, so that it can be reused later. Use
the `*-use` briefs. It then goes down to the verification skills:

- pstack `create-verification-skill`, or `maintain-verification-skill` when the skill exists: a
  skill that drives the real USE shell, with a feature map that covers the change, proved end
  to end;
- pstack `create-formal-verification-skill`, or `maintain-formal-verification-skill`: the
  promise the change makes, checked over every case in a stated scope, shown failing on a broken
  variant, with its coverage record and sync commit.

### Upkeep loop

Keep the verification skills true to the code at the smallest cost that still catches drift.
The trigger is a change to the code a skill covers, not the calendar.

- **A formal skill is STALE.** Run pstack `maintain-formal-verification-skill` on that skill
  only. When the diff of its covered files leaves the model's steps unchanged, you do it
  yourself: rerun, move the sync commit, write why (about $0.3). When the code changed shape,
  give it to one agent (about $1).
- **Each change to USE.** The unit's verification agent adds the feature file, the journey and
  the formal check for the new code. That is part of the unit, not upkeep.
- **verify-use gets a NOTE, or every third change to USE.** Run pstack
  `maintain-verification-skill`: one Haiku source agent per feature file whose source changed
  (about $0.03 each), then one Sonnet agent for the live pass and the doc fixes (about $0.6).
  Do not run the live pass when no source agent found drift and every journey passes.
- **Each owner correction.** Follow pstack `correct` in the same turn: fix it, add the rule to
  the table at the end of this skill, and enforce it at the highest level that works when the
  rule is already listed with nothing to enforce it. At the end of each unit, read the log's
  new rows for a correction that happened twice.

Prototype code that is not part of USE, such as a translator under `prototypes/`, may stay
light: one agent per unit, checked by you against numbers already measured. A TLA+ translator
agent gets `briefs/brief-tla-translator.md` plus a unit brief like those in
`prototypes/use-to-tla/units/*/briefs/`. At the close of each TLA+ unit, spawn the
`tla-reviewer` agent (`.claude/agents/tla-reviewer.md`) with the unit's scope file.

## Close a unit

A unit is done only when every item below holds. Each item points to the section that defines it.

1. **Gate.** You run the gate with the hidden checks, and you read the diff: its size, the line endings, and the role split (`ci/check-role-split.sh` in the fork). See "One bug, three roles".
2. **Verification skill.** For a change to USE, the unit's verification agent adds the feature file and the journey with pstack `create-verification-skill` or `maintain-verification-skill`, proved end to end. See "Changes to USE itself".
3. **Formal verification skill.** The same agent adds the formal check with pstack `create-formal-verification-skill` or `maintain-formal-verification-skill`: every case of a stated scope, a broken variant that fails, the coverage record and the sync commit. A unit of the TLA+ plugin always has both skills. Any other unit with no formal check logs why.
4. **Upkeep.** `ci/skill-checks.sh` passes. A STALE formal skill and a NOTE from `verify-use` go through the "Upkeep loop".
5. **Blind check.** A TLA+ unit gets its `tla-reviewer` pass, handled as `.claude/agents/tla-reviewer.md` says.
6. **Corrections.** Each owner correction during the unit went through pstack `correct`: the fix, the rule in the table below, and its enforcement. Read the log's new rows for a correction that happened twice.
7. **Ship.** The draft PR to `TLA+` is green in CI and merged. `save-unit.py` saves the briefs, evidence and hidden checks in the same change.
8. **Records.** The protocol box is ticked with its evidence, the log has the unit's rows, and `RESUME.md` and the handoff are current. No PR to `TLA+` stays open before the next unit starts.

## Gates

The ModelValidator's gate, `ci/gate.sh`, is in `briefs/brief-common.md`. TLA+ work uses its own
gate, named in its briefs.

## Shipping

- Start each worktree from a freshly fetched `origin/develop`. During experimental work it is
  `origin/TLA+`, which already has `develop` merged in.
- Push each unit to its own `claude/<topic>-<ts>` branch and open one draft PR for it, with the
  headings Why, Decision and reasons, What changed, Verification, Found, not fixed. CI on that PR
  is the unit's gate. Merge the PR once CI is green.
- On an experimental branch, such as `TLA+` in each repo, the rules on branches, merges, PR
  targets and scope are in `prototypes/use-to-tla/TLA-PROTOCOL.md`, sections "Branches" and
  "Push guard".
- Open an issue for each bug found and not fixed.
- Privacy: no session links, no local paths and no personal data in commits, PRs, issues or
  files. AI mentions are fine. A commit message ends with a `Co-Authored-By: Claude <model>`
  line only. `.claude/hooks/privacy-gate.sh` checks each push and each GitHub post.

## Decisions persist

- Before you ask the owner anything, search this skill, `CLAUDE.md`, the session rules and the
  work's protocol and log. When they answer it, apply the answer and do not ask.
- When the owner has to repeat a decision, treat it as a bug: in the same turn, write the
  decision where the next agent reads it (this skill, the protocol, the session rules) and log it.
- A rule, gate or hook you fix applies in this session too, not from the next one.
- Keep a handoff file and the protocol's checkboxes current, so the work survives a compaction.
  Re-read both after one. Before a session ends, put in the repository everything a fresh
  container needs. For the TLA+ work, that is `prototypes/use-to-tla/RESUME.md` and the unit
  records. A new session reads them first.
- "go", "oui" and "je valide" approve the step you proposed. Carry it out to the end without
  asking again. After a budget top-up, spend it on the goal the owner named; start a new phase
  only when the owner says so.
- Durable briefs, skills and scripts go in the repo. The owner's own mode-keeping setup (output
  style, session rules, settings) stays local.

## Decide without asking

You take the decisions on spec text, on changes to USE's language and on architecture that the
owner would otherwise take. The owner keeps scope, phase order and budget. Never ask for a
one-off exception to a rule or a check. Follow the rule, or change it with a logged decision.

Before you act, write a triage in the unit's `units/<unit>/evidence/` folder. For work outside a
unit, write it in the log row's `why`. The triage gives:

- the decision in one sentence, and its class;
- the ambitions and the oracles at stake;
- the skill you keep, and the question it answers;
- the proof, as a command;
- the reversal criterion, which is the observed fact that would show the decision wrong.

Ambitions never move. They are the goal at the top of this skill: never wrong in silence, the
transformed USE as the reference judged by a hand-written probe, and a derived artifact that is
generated, never maintained by hand. Oracles may move. They are USE 7.5 output, ModelValidator
output, goldens and earlier test expectations. Accept a gap with an oracle only when its log row
names the oracle, the file, the line and what differs, and justifies the gap by one ambition.

Each class has one skill and one proof.

| Class | Decision | Skill | Proof |
| --- | --- | --- | --- |
| D1 | The wording or place of an approved rule | None | Moved text: `git diff --color-moved=dimmed-zebra --color-moved-ws=allow-indentation-change` shows it moved, not rewritten. A reworded rule: a reviewer agent finds no change of meaning |
| D2 | A rule the spec does not state | pstack `interrogate` | A failing test commit, then a green commit |
| D3 | A contract between components | pstack `architect` | The contract tests pass, and an architecture test enforces the component cut |
| D4 | A change to USE's language | pstack `blast-radius` | The change runs over the whole test corpus. The triage names the form chosen and the forms rejected |

A D3 design names components, not only modules. Each component is one package behind a port with
a contract.

The verdict of the kept skill decides. When two options stay open, one Opus agent picks. Apply
the decision, then tell the owner one line with the decision, its class and its log row.

Record one log row per decision, with `class` set. When the owner reverses a decision, put the
`ts` of a new row that names it in the `reversed_by_owner` cell of the reversed row.
`ci/decision-rates.py`, the first step of `tla-ci.sh`, fails when a class has two reversals among
its last ten rows. Then add one skill or proof step to that class, as a D1 row.

## Talking to the user

- When the owner asks a question, answer it first, with evidence, before you start work. A
  yes-or-no question gets yes or no in the first words.
- Answer in the question's own terms. A question about the product gets the product's terms:
  its components, their state and its numbers, not the process that builds them. Failure: the
  owner asked for diagrams of the plugin's components and their development state. The lead
  answered with the state of the process, and the owner said "You did not answer my question at
  all. I asked about the components. You answered with methodology."

Answer in the user's language. Use short sentences and plain words. Lead with what changed for
them, give each claim its evidence, and say what is left and what it costs.

- When the owner states or changes a goal, restate it in your own words before you plan.
- When the owner asks whether a limit is real, say whether it is a real constraint or a
  shortcut taken by an agent.

- Everything committed is in idiomatic software-engineering English, whatever language the
  conversation uses.
- Label each claim: measured (run in this session), read (file and line), inferred, or from
  memory. A committed result that was not rerun is read, not measured.
- When two of your earlier claims conflict, give one answer and say which claim you withdraw.
- Treat the user's directions as leads, not as a spec. Derive the method from the skills it
  calls for. When the user names a skill, read it in full and apply it. Record what each
  applied skill produced and changed, in the plan that the work keeps in the repo.

## Rules and what enforces them

When the owner corrects you, fix the mistake and add its rule here. A rule already listed with
nothing to enforce it is a repeat: enforce it at the highest level in the same change.
Enforce each architecture or code rule with a standard tool that the build runs, such as ArchUnit,
`javac -Xlint:all -Werror`, Error Prone, ruff or shellcheck, not with a scanner written for the
purpose.

| Rule | Enforced by |
| --- | --- |
| Nothing from experimental work goes into `develop`; its PRs target the experimental branch | `prototypes/use-to-tla/githooks/pre-push` refuses pushes to `develop`, `main` and `master`. The project hook `.claude/hooks/tla-pr-target.py` refuses a `gh api` call that creates or retargets a PR to `develop`, except a "do not merge" showcase. It refuses the merge of a PR whose base, which it reads with `gh api`, is not `TLA+` |
| A fix the experimental work needs, a shared CI file included, lands on the experimental branch; never ask the owner to merge into `develop` | On `TLA+`, the fork's `shared` job reads the shared files from the plugins' `TLA+` (`SHARED_REF`), so no fix waits on `develop` |
| One agent never writes both the tests and the code of a change to USE | `ci/check-role-split.sh` in the fork, run by the `pre-push` guard and by CI on `TLA+`; proved on a set-aside commit that mixed them |
| An agent's commit keeps each file's line endings | The same script in the fork. In this repo, `ci/hygiene.sh`, which CI runs on each PR, fails a file with mixed line endings or switched between CRLF and LF |
| A verification skill stays true to the code it covers | `ci/verification-sync.sh` in the fork's CI on `TLA+` fails when a covered file changed after a skill's sync commit; `ci/skill-checks.sh` reruns every check on each push |
| A hidden check stays out of every implementer's checkout until its unit is merged | Nothing while the unit is open: the lead keeps it in the scratch folder. `save-unit.py` refuses a file that still holds a local path when the unit is saved |
| Experimental work starts from the experimental branch, which stays up to date with `develop` | `ci/tla-base-check.sh`, which the `pre-push` guard runs on a push to `TLA+`, refuses a unit merged from a branch cut from `develop` and a `TLA+` behind `develop` |
| No session link, local path or personal data in anything published | `ci/leak.pattern`, which three checks read: `.claude/hooks/privacy-gate.sh` on each `git push` and `gh api` call, `save-unit.py` when a unit is saved, and `ci/hygiene.sh` in CI on each PR |
| An agent stopped at its budget gets a top-up or a fresh agent to finish its task; the lead never finishes it or accepts it partial | Nothing mechanical: the budget-tracker reports "Stopped at its budget" on the agent's return, and the lead reads it. Prevention: budgets come from measured role costs plus a margin |
| Do not ask a question the skill, the rules or the protocol already answer; during the TLA+ work, the ModelValidator's code does not change and its one role is the one `TLA-PROTOCOL.md`, section "Branches", gives | `.claude/hooks/ask-only-allowed.py` refuses an `AskUserQuestion` whose header is not Budget, Deploy, Deletion, Force-push, Guard or Consent. `.claude/hooks/test-ask-only-allowed.sh` tests it. Nothing enforces the ModelValidator part |
| A test writer's expected shell output matches what the spec's tried diff prints | `prototypes/use-to-tla/ci/tests-on-tried-diff.sh`, run by the lead before the implementer starts; proved on U7's test commit, where it named the two hand-typed lines of t244 and t245 |
| Runs of the shared fork never wait on each other's lock | `prototypes/use-to-tla/ci/forklock`, which is reentrant and fails after 30 minutes instead of hanging |
| A changed task goes to a fresh agent with a new brief. A message never redirects a running agent | Nothing mechanical. The lead stops the agent and starts a fresh one, as poteto-mode's "Fresh subagents by default" says |
| Each decision gets a log row with its class, and an owner reversal is recorded on that row | `prototypes/use-to-tla/ci/decision-rates.py`, the first step of `tla-ci.sh`, fails on a log line without 8 fields and when a class has two reversals among its last ten rows |
| A unit closes only when every item of "Close a unit" holds, the verification and formal verification skills included | `verify-prototype-to-production/scripts/check-run.py` fails a step 7 unit with no `unit-close` row whose evidence covers the items. Elsewhere nothing mechanical yet |
| Each unit of the TLA+ plugin closes with a verification skill and a formal verification skill | `check-run.py` refuses a `unit-close` row whose `verify` or `formal` item does not name an existing skill folder |
| Answer the owner's question first, in its own terms. A question about the product gets its components, their state and its numbers, not the process | Nothing mechanical. A repeat: the owner corrected it again after the rule was listed |
| Enforce an architecture or code rule with a standard tool that the build runs, not with a scanner written for the purpose | Nothing yet. Once the plugin's scaffold unit lands, its build runs ArchUnit and `javac -Xlint:all -Werror` |
| Code generation is verified on the real artifact: tests, broken variants, judges, gates and verification skills. An agent rereads a design once, at the architecture, and never reruns as a second check. Design documents hold types, signatures, contracts and tables, not prose | Nothing mechanical. The prototype-to-production playbook runs one blind check at step 5. Its step 7 names what checks each fail condition: the unit's run script, `check-run.py`, or the lead reading the diff |
