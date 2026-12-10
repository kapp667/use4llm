# Spec writer: unit U8, the full SOIL `await` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u2/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written PlusCal probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error.

The minimal `await` slice (merged, fork `TLA+` d9df17f) gave USE `await cond` as a top-level
statement of an operation body, and the shell command `resume N`. Unit U8 makes `await` as
faithful to PlusCal as USE can, within one operation body. Read in the plugins checkout:
`prototypes/use-to-tla/analysis/roadmap.md` section U8 (it lists what the slice gives and what U8
adds), `units/await-slice/evidence/` (the slice's spec-await.md, triage.md, fix-1.diff: your
precedent and starting point), `analysis/gaps.md` notions 4 and 7.

## The semantic question to settle first
In PlusCal, `await` may sit anywhere inside a step, and it guards the whole step: when it is
false, the step from its label is not taken at all, and nothing of it happens. The slice blocks at
the await itself, which equals PlusCal only because a top-level await starts its own segment.
For an `await` inside `if`, `while` or a nested block, choose and justify against PlusCal, by
measurement on a PlusCal probe you translate with `tla2tools.jar` (`$TLA2TOOLS` in
`$SCRATCH/s3env.sh`):
- block at the await with a program counter that is a path in the statement tree (the call's
  state keeps what ran before the await in the same step), or
- undo the step back to its last label or the body's start and block there, as PlusCal's guard
  does, or another form you measure.
The form must give USE the states the PlusCal judge gives, and never a state it forbids. Say
how a `while` loop that awaits on each turn resumes, and what the program counter is.

## Scope
- In U8: `await` at any depth inside one operation body (`if`, `while`, `for` if feasible, nested
  blocks), with or without a label; `resume` recorded in the session history so `write` and a
  replay give the same run; every error kept explicit.
- Out of U8 unless it is a small add: a call that blocks inside another call (a nested operation
  call). PlusCal places that in procedures, unit U9. If you leave it out, it stays a runtime error,
  as in the slice.
- If the full form needs a rewrite larger than about 15 files, cut the smallest part that keeps
  USE faithful to PlusCal, and refuse the rest with a compile error and a message.

## Where
- `<worktree>` = `$SCRATCH/use-u8`
  (branch `feat-await-full` = the fork's `origin/TLA+` d9df17f). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u8/evidence`
- `$WORK` = `$SCRATCH/u8/work`
- USE home with `etc/`: `$MV_CACHE/use/use-7.5.0` with `MV_CACHE=$MV_CACHE`.
  `use -nogui -nr` reads stdin: close it (`</dev/null`).
- Plugins checkout (analysis, translator, `Split`):
  `$SCRATCH/w-u2`

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines: decision, class D4, ambitions
and oracles at stake, the forms considered and rejected, the proof (a command), the reversal
criterion. Read pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
and apply it to the safety fact: no model of USE's test corpus changes behaviour, and every
transcript of the slice's tests (ShellIT t203 to t207) stays the same unless the spec changes
it on purpose, with the reason.

## What the spec must settle, by measurement
1. Today: each nested form is a compile error (show the messages).
2. The semantics above, with a PlusCal probe for each form and the TLC states it gives.
3. Claims a test can check, each with model, command file and expected output: an await in an
   `if` branch, in a `while` body that loops, in a nested block, with a label, the history and
   replay of `resume`, each error, and the slice's tests unchanged.
4. The root of the change: files and methods, the smallest change in plain words, and the test
   class or ShellIT pair to copy.
5. The expected-states sequence of one toy for the translator unit's PlusCal judge (for example
   a consumer that loops `while true do await n > 0; n := n - 1 end`).

Try the change in a scratch copy under `$WORK`, starting from the slice's code, run your claims,
ShellIT and `mvn -pl use-core test` on it, and save the tried diff as `<evidence>/fix-1.diff`.
Keep each file's line endings: run `file` on every changed file before you save the diff.

Budget: $5. Report as the base brief says, plus the triage path, the form chosen, the number of
files the tried diff touches, and what you left out of U8 and why.
