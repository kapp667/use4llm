# Spec writer: a minimal `await` slice in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u2/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written PlusCal probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error.

This unit settles the one open question of the widened hypothesis: can USE's evaluator stop an
operation body at `await cond;` and resume it later, after another call changed the state, so
that USE reaches the same states as PlusCal's `await`? Keep it the smallest slice that answers
the question. The full `await` (unit U8) and processes (unit U9) come later and build on it.
Read, in the plugins checkout below: `prototypes/use-to-tla/analysis/recommendations.md`
("Settle the concurrency question first"), `analysis/roadmap.md` (units U8 and U9),
`analysis/gaps.md` (notions 4, 5 and 7, with their "Limits").

## Where
- `<worktree>` = `$SCRATCH/use-await`
  (branch `feat-await-slice` = the fork's `origin/TLA+`, which has `label`, `assert`, `goto`,
  `powerset` and constants). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/await/evidence`
- `$WORK` = `$SCRATCH/await/work`
- USE home with `etc/`: `$MV_CACHE/use/use-7.5.0`. `use -nogui -nr` reads stdin:
  close it (`</dev/null`) or the run waits.
- Plugins checkout (analysis, translator, its `Split` stage that turns labels into PlusCal-like
  segments): `$SCRATCH/w-u2`
- Precedent, a SOIL statement added the same way, with its triage and tried diff:
  `w-u2/prototypes/use-to-tla/units/u3b-goto/evidence/` (spec-goto.md, triage.md, fix-1.diff).
  Make `await` a keyword only in statement position, as `label`, `assert` and `goto` did.

## Decision record (use-mode "Decide without asking", class D4)
This is a change to USE's language and evaluator. Before the claims, write `<evidence>/triage.md`,
at most 25 lines: decision, class D4, ambitions and oracles at stake, the forms considered and
rejected, the proof (a command), the reversal criterion. Read pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
and apply it to the safety fact: no model of USE's test corpus changes behaviour, which you show
by running the tried build over the corpus your base brief names.

## What the spec must settle, by measurement
1. Today: `await` is refused by the parser (show it); a model with a name `await` parses.
2. How USE keeps a call open today. Measure, with file and line: the call stack in `MSystem`, how
   `openter` and `opexit` keep a contract-only call open across shell commands, how a command is
   undone as a unit, and how `goto` and `label` run inside one `execute`. Say what the evaluator
   needs to stop a body mid-way and resume it: a program counter, a frame of SOIL variables, and
   a way to hold a call that is not on top of the stack.
3. The smallest slice that answers the question. Choose and justify, against PlusCal:
   - where `await` may sit (for example only in the top-level sequence of a body, so the program
     counter is an index, as `gaps.md` notion 4 suggests), and what it means on the first reach;
   - what a blocked call is: the shell command that reached it returns, the call stays open and
     blocked, and the shell shows it as blocked;
   - how a blocked call resumes: a shell command that retries it, or each later command; it
     resumes only when the condition holds, then runs to its next await or its end;
   - two open calls on two objects at once, so one can block while the other makes the
     condition true: this is the slice's stand-in for two processes;
   - what happens to `@pre`, `result`, postconditions and undo when a call spans several
     commands (`gaps.md` notion 4, "Limits"): choose, say why, and keep each case an explicit
     error or a stated rule, never a silent success;
   - every compile error and runtime error, each with its message.
   If the evaluator cannot do this without a rewrite larger than about 15 files, say so with the
   evidence: that answer settles the question too, and it is a valid result of this unit.
4. A toy model for the PlusCal judge: a producer and a consumer on one buffer, the consumer's
   body `await buffer->notEmpty(); ...`. Give the shell command file and the sequence of states
   USE must print, so that the translator unit can compare it with a hand-written PlusCal probe.
5. Claims a test can check, each with model, command file and expected output: block, resume
   after another call, stay blocked when the condition is still false, two calls blocked at once,
   each error, the keyword usable as a name, and one existing model that must behave as before
   (byte-identical transcript).
6. The root of the change: files and methods (grammar, AST node, `MStatement` subclass, the
   evaluator's way to suspend and resume, the call stack, the shell command, printers), the
   smallest change in plain words, and the existing test class or ShellIT pair to copy.

Try the change in a scratch copy under `$WORK`, run your claims and the corpus on it, and save the
tried diff as `<evidence>/fix-1.diff`. Keep each file's line endings: run
`git diff --stat` and `file` on every changed file before you save the diff, because the goto
unit's tried diff turned an LF file into CRLF.

Budget: $5. Report as the base brief says, plus the triage path, the number of files the tried
diff touches, and a one-line answer: can USE stop and resume a body, yes or no, with the evidence.
