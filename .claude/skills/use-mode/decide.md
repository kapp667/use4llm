Extends pstack skills/principle-never-block-on-the-human/SKILL.md, skills/poteto-mode/playbooks/prototype.md, skills/architect/SKILL.md, skills/arena/SKILL.md, skills/interrogate/SKILL.md, skills/blast-radius/SKILL.md.

# Decide

Read this file before you ask the owner anything. Read it also before any decision on spec text,
on USE's language or on architecture that the owner would otherwise take.

The owner, 2026-12-09: while the owner is away, every question you would put to the owner goes
through this file first. Ask only when this file cannot answer the question. Most of the time it
can.

Never ask for a one-off exception to a rule or a check. Follow the rule, or change it with a
logged decision.

## 1. Find the answer that already exists

Search in this order, and stop at the first answer:

1. The owner's words since the last compaction, and the handoff file.
2. use-mode: `SKILL.md`, this file, `playbooks/`, `reference/` and `briefs/`.
3. `CLAUDE.md`, the session rules, `prototypes/use-to-tla/TLA-PROTOCOL.md` and `RESUME.md`.
4. The logs, owner rows first: `grep -i <keyword>` over `prototypes/use-to-tla/tla-protocol-log.tsv`
   and the run's `decisions.tsv`.
5. The issues and PR threads, with `gh api -X GET search/issues -f q='<keyword> repo:<owner>/<repo>'`.

Apply an answer you find. Do not ask it. A question the owner already answered is a repeat:
follow `playbooks/persist.md`.

## 2. Sort the question

The owner keeps six topics. They are the only headers the ask hook lets through.

| Header | What the owner decides |
| --- | --- |
| Budget | An amount beyond the budget left, or a top-up |
| Deploy | A release, a publication outside the repositories, or a merge into `develop` |
| Deletion | Deleting data, a branch, or a file the owner did not list |
| Force-push | Rewriting a shared history |
| Guard | A change to a hook, a githook or the settings that guard the work |
| Consent | Scope, phase order, starting a new phase, or departing from a written rule or check |

Every other question is yours to decide. Go to section 3. For an owner topic, still run sections
3 to 6, so that the question you ask carries a recommendation, then go to section 8.

## 3. Triage

Before you act, write a triage in the unit's `units/<unit>/evidence/` folder. For work outside a
unit, write it in the log row's `why`. The triage gives:

1. **Decision.** The choice, in one sentence.
2. **Class.** D1 to D4, from section 5. When two classes fit, take the higher one.
3. **Ambitions at stake.** Their ids, from section 4.
4. **Oracles at stake.**
5. **Options.** At least two, one line each. "Refuse the construct with a message" is an option.
6. **Skills kept.** Each one with the question it answers.
7. **Skills dropped.** Each one with its reason. Cost is a reason only with the budget left and
   the measured cost of the skill.
8. **Proof.** The command whose result settles the decision.
9. **Reversal criterion.** The observed fact that would show the decision wrong.

## 4. Ambitions and oracles

Ambitions never move.

| Id | Ambition | Source |
| --- | --- | --- |
| A1 | Never wrong in silence: the right answer, or an explicit refusal | `SKILL.md`, The goal |
| A2 | For work that extends USE's language, the transformed USE is the reference, judged by a hand-written probe in the target language. USE 7.5 and the ModelValidator are not | `SKILL.md`, The goal |
| A3 | A derived artifact is generated from the USE model and never maintained by hand | `SKILL.md`, The goal |
| A4 | USE checks the TLA+ plugin under construction, and the plugin's Java code conforms to that USE model | `SKILL.md`, The goal |
| A5 | A change to USE keeps full quality and stays compatible with `develop` | `playbooks/use-change.md` |
| A6 | Nothing from experimental work goes into `develop` before the owner says so | `TLA-PROTOCOL.md`, Branches |

Oracles may move. They are USE 7.5 output, ModelValidator output, the prototype translator's
output, goldens and earlier test expectations. Accept a gap with an oracle only when its log row
names the oracle, the file, the line and what differs, and justifies the gap by one ambition id.

When no option keeps every ambition, take the refusal. The plugin or the translator refuses the
construct with a message that names the open question. Add the question under "Waiting on the
owner" in `RESUME.md`, with the option you recommend, and go on with the work. This is not a
question to the owner: nothing waits on the answer.

## 5. Classes

Each class has one skill and one proof.

| Class | Decision | Skill | Proof |
| --- | --- | --- | --- |
| D1 | The wording or place of an approved rule | None | Moved text: `git diff --color-moved=dimmed-zebra --color-moved-ws=allow-indentation-change` shows it moved, not rewritten. A reworded rule: a reviewer agent finds no change of meaning |
| D2 | A rule the spec does not state | pstack `interrogate` | A failing test commit, then a green commit |
| D3 | A contract between components | pstack `architect` | The contract tests pass, and an architecture test enforces the component cut |
| D4 | A change to USE's language | pstack `blast-radius` | The change runs over the whole test corpus. The triage names the form chosen and the forms rejected |

A D3 design names components, not only modules. Each component is one package behind a port with
a contract.

## 6. Who decides

The verdict of the kept skill decides. When two options stay open, one Opus agent picks, and the
log row says so. After pstack `arena`, read the judge's verdict and the lines it cites, never the
candidates' designs. Apply the decision, then tell the owner one line with the decision, its
class and its log row.

## 7. Record

Record one log row per decision, with `class` set. When the owner reverses a decision, put the
`ts` of a new row that names it in the `reversed_by_owner` cell of the reversed row.
`ci/decision-rates.py`, the first step of `tla-ci.sh`, fails when a class has two reversals among
its last ten rows. Then add one skill or proof step to that class, as a D1 row.

The protocol alone does not make decisions better. A sister project replayed past owner questions
with and without such a file and got the same answers. The reversal count per class is the signal.

## 8. When this file cannot answer

Ask the owner only in two cases:

- Section 2 sorted the question to an owner topic.
- Sections 3 to 6 left no decision: no skill gives a verdict, no option keeps every ambition, and
  the refusal of section 4 would stop the goal the owner named.

The question uses `AskUserQuestion`. Its header is the topic. Its first option is the
recommendation, marked "(Recommended)". Its text ends with a line that starts with `Decide:` and
names the section of this file that stopped, and why. `.claude/hooks/ask-only-allowed.py` refuses
a question whose header is not an owner topic, or whose text has no `Decide:` line.
