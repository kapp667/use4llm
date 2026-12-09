# Spec writer: unit U9b, PlusCal `procedure`, `call` and `return` in USE (kapp667/use4llm)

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

U9a (fork `TLA+` 207d08b) gave USE processes: a class with one `process` operation, each
instance a process with its own frame and program counter, and the shell command `step p` that
runs one PlusCal step, label to label. A call made inside a step runs to its end, and an `await`
that blocks inside a called operation is an error (U8). U9b gives a process PlusCal procedures.

Read in the plugins checkout `$PLUGINS` (branch `TLA+`):
`prototypes/use-to-tla/analysis/roadmap.md` section U9, `units/u9a-process/evidence/`
(spec-u9a.md, triage.md, fix-1.diff: your precedent and starting point), and the `tla-reference`
playbook `.claude/skills/tla-reference/playbooks/pluscal.md` (procedures, `call`, `return`, the
per-process call stack, labels after a call).

## The semantic question to settle first
In PlusCal a process calls a procedure with `call P(args)`. The procedure's labels are steps of
the calling process, its parameters and local variables live on a call stack per process, an
`await` in it blocks the process, and `return` resumes the caller at the label after the call.
Choose the USE form that gives exactly those states, and justify it by measurement on a PlusCal
probe you translate with `tla2tools.jar` (`$TLA2TOOLS` in
`$SCRATCH/s3env.sh`). Say:
- which USE operation is a procedure (for example a labelled operation called from a process
  body), and what stays as today (an unlabelled callee runs inside the step);
- what a step is when a process calls a procedure, steps inside it, blocks at an `await` in it,
  and returns; what the program counter and `step` listing show;
- how parameters, locals and a result work, and what is refused (recursion, if the thinnest slice
  leaves it out);
- how `write` and replay record it, and every error.

## Scope
- In U9b: a process that calls a labelled operation as a PlusCal procedure, with steps inside it,
  an `await` that blocks the process inside it, and `return`.
- Out: refinement (U9c). Anything the thinnest slice leaves out stays an explicit error.
- If the form needs a rewrite larger than about 12 files, cut further and refuse the rest.

## Where
- `<worktree>` = `$SCRATCH/use-u9b`
  (branch `feat-procedure` = the fork's `origin/TLA+` 207d08b). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u9b/evidence`
- `$WORK` = `$SCRATCH/u9b/work`
- USE home with `etc/`: `$USE_RELEASE` from the env file above. `use -nogui -nr` reads stdin:
  close it. The disk is small: delete TLC state folders once read.

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines: decision, class D4, ambitions
and oracles at stake, the forms considered and rejected, the proof (a command), the reversal
criterion. Apply pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
to the safety fact: no model of USE's test corpus changes behaviour, and every transcript of the
await and process tests stays the same unless the spec changes it on purpose, with the reason.

## What the spec must settle, by measurement
1. Today: what a process that calls a labelled operation does, and the error for an await inside
   it.
2. The semantics above, with a PlusCal probe of two processes that call a procedure holding a
   label and an `await` (for example a lock taken inside the procedure), and the TLC states.
3. Claims a test can check, each with model, command file and expected output.
4. The root of the change: files and methods, the smallest change in plain words, and the tests
   to copy (U9a's).
5. The expected states of the toy for the translator unit's PlusCal judge, and how the
   translator should read a procedure.

Try the change in a scratch copy under `$WORK`, run your claims, ShellIT and
`mvn -pl use-core test` on it, and save the tried diff as `<evidence>/fix-1.diff`, without test
files. Keep each file's line endings: run `file` on every changed file before you save the diff.

Budget: $5. Report as the base brief says, plus the triage path, the form chosen and the forms
rejected, the number of files the tried diff touches, and what you left out and why.
