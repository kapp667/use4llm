# Spec writer: unit U4a, PlusCal `either` and `with` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written PlusCal probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error.

The prototype exists to decide one hypothesis, cheaply: a TLA+ spec generated from a USE model
means what the transformed USE does. Apply pstack's Laziness Protocol
(`$PSTACK/skills/principle-laziness-protocol/SKILL.md`):
cut the thinnest slice that settles the question below, and refuse the rest with a message.

U9 (fork `TLA+` e85ddb4) gave USE processes, PlusCal procedures and a refinement map: a class
with one `process` operation, each instance a process, the shell command `step p` that runs one
PlusCal step, and `refines atomic`. Every SOIL statement is deterministic today: `for` over an
unordered collection is refused by the translator, and `any` picks one element. U4a gives USE
PlusCal's nondeterministic statements `either S1 or S2 end` and `with v in S do T end`. The
roadmap's third row, `CHOOSE` over a set, needs no USE change and is a later translator unit
(U4b): it is out.

Read in the plugins checkout `$PLUGINS` (branch `TLA+`):
`prototypes/use-to-tla/analysis/roadmap.md` section U4 and `analysis/gaps.md` notion 6 (actions
as relations), `units/u9c-refines/evidence/` and `units/u9a-process/evidence/` (spec, triage,
fix-1.diff: your precedents), and the `tla-reference` playbook
`.claude/skills/tla-reference/playbooks/pluscal.md` (`either`, `with`, labels inside them, how they
translate to `\/` and `\E`).

## The semantic question to settle first
In PlusCal, `either S1 or S2 end either` and `with v \in S do T end with` make a step
nondeterministic: TLC follows every branch and every element, so one step has a set of successor
states. USE runs one state at a time. Choose the USE form that gives exactly PlusCal's successor
set, and say how a user and a test see that set. For example: inside `step p`, a choice point
stops and lists its options, and `step p <choice>` (or a `choose` command) picks one, so that
running every choice gives every successor; or the shell enumerates the successors. Justify the
form by measurement on a PlusCal probe of two processes whose step holds an `either` and a `with`,
translated with `pcal.trans` and checked by TLC (`$TLA2TOOLS` in
`$SCRATCH/s3env.sh`). Say:
- the syntax of both statements, where they may appear (process bodies, procedures, ordinary
  operations), and what a call outside a process does with them (refuse, or pick, and why);
- how a choice is made and recorded, so that `write` and replay rebuild the same run;
- an empty `with` set and an `await` inside a branch (PlusCal: the branch is disabled);
- what the thinnest slice refuses (for example labels inside a branch, nesting).

## Scope
- In U4a: `either`/`or` and `with v in S`, in process steps at least, with USE giving every
  PlusCal successor and nothing else.
- Out: `CHOOSE` (U4b). Anything the thinnest slice leaves out stays an explicit error.
- If the form needs a rewrite larger than about 12 files, cut further and refuse the rest.

## Where
- `<worktree>` = `$SCRATCH/use-u4a`
  (branch `feat-either` = the fork's `origin/TLA+` e85ddb4). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u4a/evidence`
- `$WORK` = `$SCRATCH/u4a/work`
- USE home with `etc/`: `$USE_RELEASE` from the env file above. `use -nogui -nr` reads stdin:
  close it. The disk is small: delete TLC state folders once read.

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines: decision, class D4, ambitions
and oracles at stake, the forms considered and rejected, the proof (a command), the reversal
criterion. Apply pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
to the safety fact: no model of USE's test corpus changes behaviour, and every transcript of the
await, process, procedure and refinement tests stays the same unless the spec changes it on
purpose. Check that `either`, `or` and `with` as new keywords break no model or identifier in the
corpus, or choose words that do not.

## What the spec must settle, by measurement
1. Today: what USE does with these forms (parse error) and with the nearest existing statements.
2. The semantics above, with the PlusCal probe and its TLC successor states.
3. Claims a test can check, each with model, command file and expected output.
4. The root of the change: files and methods, the smallest change in plain words, and the tests
   to copy (U9a's).
5. The expected states of the toy for the translator unit's PlusCal judge, and how the
   translator should read each statement (`\/` per branch, `\E v \in S`).

Try the change in a scratch copy under `$WORK`, run your claims, ShellIT and
`mvn -pl use-core test` on it, and save the tried diff as `<evidence>/fix-1.diff`, without test
files. Keep each file's line endings: run `file` on every changed file before you save the diff.

Budget: $5. Report as the base brief says, plus the triage path, the form chosen and the forms
rejected, the number of files the tried diff touches, and what you left out and why.
