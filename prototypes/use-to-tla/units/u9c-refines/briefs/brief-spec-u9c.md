# Spec writer: unit U9c, the refinement map (`INSTANCE ... WITH`) in USE (kapp667/use4llm)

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

U9a and U9b (fork `TLA+` f8e9f7c) gave USE processes and PlusCal procedures: a class with one
`process` operation, each instance a process, the shell command `step p` that runs one PlusCal
step, and calls to labelled operations as procedures. U9c is the last part of roadmap U9: the
refinement map. Today the translator writes `INSTANCE ... WITH` and `PROPERTY Refines` only from
the settings annotation `@tla(refines="atomic")` (plugins `translator/.../Settings.java` near line
273, `Ops.java` near line 388, probe `ann3:birth_write`, judge `analysis/phase-g/run-g1.sh`). The
roadmap wants it native in USE, with no settings line.

Read in the plugins checkout `$PLUGINS` (branch `TLA+`):
`prototypes/use-to-tla/analysis/roadmap.md` section U9, `units/u9b-procedure/evidence/` and
`units/u9a-process/evidence/` (spec, triage, fix-1.diff: your precedents), the annotation form
above with `analysis/phase-g/` (`run-g1.sh`, `Transfer.tla`, `TransferRacy.tla`), and the
`tla-reference` playbooks `.claude/skills/tla-reference/playbooks/tla.md` and `tlc.md` (`INSTANCE`,
`WITH`, refinement as `PROPERTY`, stuttering).

## The semantic question to settle first
A TLA+ refinement says that every behaviour of the concrete spec, seen through a map of its
variables, is a behaviour of the abstract spec, up to stuttering. In the annotation form the
abstract spec is the atomic reading of the model (each operation call one step) and the concrete
one is the labelled reading. Choose the USE form that gives this meaning natively, and say what
USE itself does with it, so that the hypothesis "the generated spec means what USE does" has a
USE side to compare. For example: USE checks, at each `step` or call, that the mapped state change
is a step of the abstract reading or a stutter, and reports an explicit error when it is not.
Justify the form by measurement on a TLA+ probe with `INSTANCE ... WITH` that TLC checks
(`$TLA2TOOLS` in `$SCRATCH/s3env.sh`),
with one map that refines and one wrong map that TLC rejects. Say:
- the declaration (where it is written, what it maps, what the abstract spec is);
- what USE checks, when, and every error, including the error for a wrong map;
- how `write` and replay record it;
- what is refused in the thinnest slice (for example a map onto another model file, hidden
  variables).

## Scope
- In U9c: the native refinement declaration, USE's check of it on the steps it runs, and the
  meaning the translator must give it (`INSTANCE ... WITH` and `PROPERTY Refines`).
- Out: anything the thinnest slice leaves out stays an explicit error. The annotation form stays
  as it is.
- If the form needs a rewrite larger than about 12 files, cut further and refuse the rest.

## Where
- `<worktree>` = `$SCRATCH/use-u9c`
  (branch `feat-refines` = the fork's `origin/TLA+` f8e9f7c). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u9c/evidence`
- `$WORK` = `$SCRATCH/u9c/work`
- USE home with `etc/`: `$USE_RELEASE` from the env file above. `use -nogui -nr` reads stdin:
  close it. The disk is small: delete TLC state folders once read.

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines: decision, class D4, ambitions
and oracles at stake, the forms considered and rejected, the proof (a command), the reversal
criterion. Apply pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
to the safety fact: no model of USE's test corpus changes behaviour, and every transcript of the
await, process and procedure tests stays the same unless the spec changes it on purpose.

## What the spec must settle, by measurement
1. Today: what USE does with a model that wants a refinement (the annotation form is a comment to
   USE).
2. The semantics above, with the TLA+ probe, its TLC result for a right map and a wrong map.
3. Claims a test can check, each with model, command file and expected output.
4. The root of the change: files and methods, the smallest change in plain words, and the tests
   to copy (U9a's and U9b's).
5. The expected result for the translator unit's judge: the TLA+ module pair it should generate,
   and the wrong map that TLC must reject.

Try the change in a scratch copy under `$WORK`, run your claims, ShellIT and
`mvn -pl use-core test` on it, and save the tried diff as `<evidence>/fix-1.diff`, without test
files. Keep each file's line endings: run `file` on every changed file before you save the diff.

Budget: $5. Report as the base brief says, plus the triage path, the form chosen and the forms
rejected, the number of files the tried diff touches, and what you left out and why.
