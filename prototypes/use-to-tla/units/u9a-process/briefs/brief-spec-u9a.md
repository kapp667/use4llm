# Spec writer: unit U9a, PlusCal `process` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written PlusCal probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error.

U9 of the roadmap is split in three units: U9a `process` (this one), U9b `procedure`, `call`
and `return` with a call that blocks inside another call, U9c the refinement map
(`INSTANCE ... WITH`). U9a gives USE processes that interleave as PlusCal processes do, so the
translator can write a PlusCal-faithful multiprocess spec from a native declaration instead of
the `@tla(calls)` annotation pool it writes today.

Read in the plugins checkout `$PLUGINS` (branch `TLA+`):
- `prototypes/use-to-tla/analysis/roadmap.md` section U9, and `analysis/gaps.md` notion 5
  (concurrent processes) and the fairness notion;
- `units/u8-await/evidence/` and `units/await-slice/evidence/`: how USE now blocks a call at an
  `await`, keeps it outside the call stack, and continues it with `resume N`. That mechanism is
  your likely base: a blocked call already owns its own frame and program counter;
- `analysis/phase-g/` (`run-g1.sh`, `Transfer.tla`, `racy.use`, `locked.use`): today's
  annotation form and its PlusCal judge;
- the `tla-reference` skill, `.claude/skills/tla-reference/playbooks/pluscal.md`, for what a
  PlusCal process, `self`, a process set and `fair` mean.

## The semantic question to settle first
A PlusCal process set `process P \in S` runs one body per element of `S`, each with its own `pc`
and local variables, and TLC interleaves their steps: one step is one label-to-label segment of
one process. Choose a USE form that gives exactly those states, and justify it by measurement on
a PlusCal probe you translate with `tla2tools.jar` (`$TLA2TOOLS` in
`$SCRATCH/s3env.sh`). Say:
- how a model declares a process set and its body (forms to weigh: a `process` declaration in
  the grammar, an `active` class whose instances each run one operation, or an annotation; pick
  the one an LLM would write and that the translator can read, and name the rejected forms);
- how the shell runs one step of one process (for example a command that names the process),
  and how `check` and `write` see it, so a USE session can replay any TLC trace step by step;
- what a step is (label to label, as PlusCal; a call runs through an `await` that holds and stops
  only at a false one, as U8 and the fix of issue 196 decided), and what `self` is;
- how `fair` (weak and strong) is declared on a process, even if USE only records it;
- what happens when a process ends, when all are blocked, and every error.

## Scope
- In U9a: a process set with a body, its own frame and program counter, steps interleaved by
  shell commands, `self`, `fair` recorded for the translator, `write` and replay.
- Out: procedures, `call` and `return`, a call that blocks inside another call (U9b); refinement
  (U9c). If they are needed, keep today's error.
- If the full form needs a rewrite larger than about 15 files, cut the smallest part that keeps
  USE faithful to PlusCal, and refuse the rest with a compile error and a message.

## Where
- `<worktree>` = `$SCRATCH/use-u9a`
  (branch `feat-process` = the fork's `origin/TLA+` 03dbaef). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u9a/evidence`
- `$WORK` = `$SCRATCH/u9a/work`
- USE home with `etc/`: `$USE_RELEASE` from the env file above. `use -nogui -nr` reads stdin:
  close it (`</dev/null`).
- The disk is small: delete large TLC state folders once you have read them.

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines: decision, class D4, ambitions
and oracles at stake, the forms considered and rejected, the proof (a command), the reversal
criterion. Read pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
and apply it to the safety fact: no model of USE's test corpus changes behaviour, and every
transcript of the await tests stays the same unless the spec changes it on purpose, with the
reason.

## What the spec must settle, by measurement
1. Today: what a process declaration gives (show the messages), and how far `await` and
   `resume` already go toward two interleaved callers.
2. The semantics above, with a PlusCal probe and the TLC states it gives.
3. Claims a test can check, each with model, command file and expected output: two processes
   that race on a shared counter with a label between read and write (USE must reach the lost
   update TLC finds), the same with a lock taken by `await`, `self`, a process that ends, all
   blocked, `fair` recorded, `write` and replay, each error, and the await tests unchanged.
4. The root of the change: files and methods, the smallest change in plain words, and the test
   class or ShellIT pair to copy.
5. The expected states of the race toy for the translator unit's PlusCal judge, and how the
   translator should read the declaration.

Try the change in a scratch copy under `$WORK`, run your claims, ShellIT and
`mvn -pl use-core test` on it, and save the tried diff as `<evidence>/fix-1.diff`. Keep each
file's line endings: run `file` on every changed file before you save the diff.

Budget: $5.5. Report as the base brief says, plus the triage path, the form chosen and the forms
rejected, the number of files the tried diff touches, and what you left out of U9a and why.
