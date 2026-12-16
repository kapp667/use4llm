---
name: use-mode
description: >-
  Lead multi-agent bug fixing in kapp667/use4llm, the repository of USE and its bundled
  plugins, on top of /poteto-mode, within a fixed budget: a clear spec first, then separate
  agents for the tests and the fix, each on the cheapest model that does its role well, with
  hidden journeys and one gate script as the judge. Use for /use-mode, or when you orchestrate
  fixes of USE or the ModelValidator plugin.
disable-model-invocation: true
---
Extends pstack skills/poteto-mode/SKILL.md.

# Use mode

Follow `/poteto-mode`. This skill adds how to lead work in this repository when the budget is
fixed and the work is done by agents: the project's facts, roles and gates. Method stays with
pstack. Paths below are relative to this folder.

## The goal

Every tool these forks build is never wrong in silence. It gives the right answer, or it refuses
with an explicit message. pstack `poteto-mode` opens every brief, PR `## Why` and report with this
goal. The ModelValidator's goal and gates are in `briefs/brief-common.md`. The ambitions that never
move are in `decide.md`, section 4.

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

The owner's rule of 2026-12-09 refines this order. Where a pstack rule and an owner rule, this skill's included, conflict on engineering method, follow pstack and log an `override` row that names both. The owner's guards stay above pstack: privacy, branches and PR targets, protected archives, deletion, force-push, budget, scope and phase order. The role models of this skill are a budget setting, so they stay. The session's own system instructions stay above all of these. For example, a new pull request opens as a draft.

## Deviations from pstack

pstack paths are relative to the pstack root. A log row is a `ts` of `prototypes/use-to-tla/tla-protocol-log.tsv`.

| pstack rule | use-mode instead | Reason | Log row | Check |
| --- | --- | --- | --- | --- |
| `skills/poteto-mode/worker.md`, "never as a draft" | Each unit's PR opens as a draft | The cloud session's system instructions require it | 2026-12-08T02:00:00Z | Nothing |
| `skills/poteto-mode/SKILL.md`, "Subagents", model per role | Roles this skill names take model and effort from `reference/roles.md`, not from the owner's pstack model rule | A budget setting: the cheapest model that does each role well | none | `.claude/hooks/pstack-acts.py` refuses an `Agent` call with no `effort`. Nothing checks the value |
| `skills/arena/SKILL.md`, Phases A and C, mixed models | All arena and eval seats run the one model of `reference/roles.md`. Seats differ by the identity their brief gives | Owner rule of 2026-12-09 | none | Nothing |
| `skills/arena/SKILL.md`, Phase D and Phase E | `decide.md` section 6 reads the judge's verdict and the lines it cites, never the candidates' designs | Inferred: the lead's tokens are for orchestration | none | Nothing |
| `skills/maintain-verification-skill/SKILL.md`, step 4 | `playbooks/upkeep.md` skips the live pass when no source agent found drift and every journey passes | Passing journeys already drive the real shell | none | Nothing |
| `skills/maintain-formal-verification-skill/SKILL.md`, step 5, "Pass" | When the model's steps did not change, the lead reruns and moves the sync commit without a broken variant | Inferred: the last broken variant still covers unchanged steps | none | Nothing |
| `skills/principle-separate-before-serializing-shared-state/SKILL.md` | `prototypes/use-to-tla/ci/forklock` serializes runs on one shared fork | Inferred, not measured: one fork build per worktree costs disk on a small fixed allowance | 2026-12-08T17:03:00Z | `ci/forklock` |
| `skills/poteto-mode/playbooks/shipping.md` step 1, a verdict from an agent that did not write the code | A translator unit gives one agent the rule, its check, the hand-written judge spec and the broken variant | Prototype code stays light. Ambition A2 asks for an independent judge | none | Nothing |
| `skills/correct/SKILL.md`, "Keep the rule table" | Rules a check enforces live in `reference/rules.md`. Rules nothing enforces stay below | Keeps this file short. A checked rule fails without a reminder | none | Nothing |

## When, read

| When | Read |
| --- | --- |
| You plan a wave, brief an agent, or an agent stops | `playbooks/lead.md` |
| The owner turns on Autonomous Run | `playbooks/lead.md`, section Autonomous Run |
| A bug or a feature, with three roles | `playbooks/fix.md` |
| A change to USE, or to anything from the fork's `develop` | `playbooks/use-change.md` |
| Prototype code under `prototypes/`, such as the TLA+ translator | `playbooks/translator-unit.md` |
| You close a unit, push it or open its PR | `playbooks/close-unit.md` |
| A STALE formal skill, a NOTE from `verify-use`, every third change to USE, or an owner correction | `playbooks/upkeep.md` |
| A compaction, a new session, its end, a repeated decision, or "go" | `playbooks/persist.md` |
| Before you ask the owner anything, or decide spec text, USE's language or architecture in the owner's place | `decide.md` |
| A model, an effort or a budget | `reference/roles.md` |
| A rule a check enforces | `reference/rules.md` |
| Any work on the Bazel build, its design or its plan | `.claude/skills/bazel-reference/SKILL.md` |
| The owner types `/unfuck`, a sub-skill of use-mode: the work is stuck, the same gate keeps failing, or the method has swallowed the goal | `unfuck/SKILL.md`. Until the thing works, it outranks levels 3 and 4 of the order of procedures. It never outranks the owner's word or the session's system instructions |

## Talking to the user

poteto-mode's "Writing the reply" holds. It adds: answer in the user's language, and say what is
left and what it costs.

- poteto-mode restates the goal on the first message. Restate it also, in your own words, each
  time the owner states or changes a goal, before you plan.
- When the owner asks whether a limit is real, say whether it is a real constraint or a
  shortcut taken by an agent.
- When the owner says "my custom mode", the owner means use-mode. A skill the owner hands over
  stays a skill, with its own `SKILL.md` and frontmatter. Place it as a sub-skill of use-mode,
  and link it from `.claude/skills/<name>` so that its slash command loads.
- Everything committed is in idiomatic software-engineering English, whatever language the
  conversation uses.
- Label each claim: measured (run in this session), read (file and line), inferred, or from
  memory. A committed result that was not rerun is read, not
  measured.
- When two of your earlier claims conflict, give one answer and say which claim you withdraw.
- Treat the user's directions as leads, not as a spec. Derive the method from the skills it
  calls for. When the user names a skill, read it in full and apply it. Record what each
  applied skill produced and changed, in the plan that the work keeps in the repo.

## Rules that nothing enforces

Nothing fails when you skip these.

- Answer the owner's question first, with evidence, before you start work, and in its own terms. A yes-or-no question gets yes or no in the first words. A question about the product gets its components, their state and its numbers, not the process that builds them. Failure: the owner asked for diagrams of the plugin's components and their development state, the lead answered with the state of the process, and the owner said "You did not answer my question at all. I asked about the components. You answered with methodology." A repeat: the owner corrected it again after the rule was listed.
- An agent stopped at its budget gets a top-up or a fresh agent to finish its task. The lead never finishes it or accepts it partial. The budget-tracker reports "Stopped at its budget" on the agent's return, and the lead reads it.
- poteto-mode's "Fresh subagents by default" covers a changed task too. A message never redirects a running agent. The lead stops the agent and starts a fresh one.
- Enforce each architecture or code rule with a standard tool that the build runs, such as ArchUnit, `javac -Xlint:all -Werror`, Error Prone, ruff or shellcheck, not with a scanner written for the purpose. Once the plugin's scaffold unit lands, its build runs ArchUnit and `javac -Xlint:all -Werror`.
- Never cut a decisive task, such as an architecture study, for budget. Ask the owner for the amount. The TLA+ plugin is a quality-control tool, built with rigor.
- Code generation is verified on the real artifact: tests, broken variants, judges, gates and verification skills. An agent rereads a design once, at the architecture, and never reruns as a second check. Design documents hold types, signatures, contracts and tables, not prose. The prototype-to-production playbook names these checks at steps 5 and 7.
