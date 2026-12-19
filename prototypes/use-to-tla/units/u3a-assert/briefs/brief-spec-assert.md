# Spec writer: the SOIL statement `assert` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written TLA+ or PlusCal probe is the independent
judge. USE must never report success wrongly: every answer is right, or an explicit error.
This unit adds to SOIL the equivalent of PlusCal's `assert P` (TLC's `Assert(P, msg)`): a
statement that does nothing when its condition holds, and stops the run with an explicit
error when it does not. It is unit U3a of the roadmap
(`prototypes/use-to-tla/analysis/roadmap.md`, section U3, on branch `TLA+` of use4llm-plugins;
`goto` is a later unit, not yours). The change must be compatible with the fork's `develop`, so
it is built on `develop`, not on the `TLA+` branch.

## Where
- `<worktree>` = `$SCRATCH/use-assert`
  (branch `feat-soil-assert`, at the fork's `origin/develop`). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u3/evidence`
- `$WORK` = `$SCRATCH/u3/work`
- USE home with `etc/`: `$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
- A precedent to follow, a SOIL statement added the same way: the `label L: stmt` statement on
  the fork's `TLA+` branch (commits 3ed049d tests, 9769a41 code; see
  `git -C <worktree> show 9769a41 --stat`, and its spec at
  `$SCRATCH/d1/evidence/spec-label.md`).
  It made `label` a keyword only in that position (`keyLabel` in `SoilBase.gpart`), so models with
  an attribute named `label` still parse. Do the same for `assert`.

## What the spec must settle, by measurement
1. Today: `assert` is refused by the parser (show it), and a model with an attribute,
   operation or variable named `assert` parses (show it). That must keep working.
2. What USE does today when a SOIL statement fails at run time inside an operation body called
   from the shell (for example a navigation on an undefined object, or a failed nested
   precondition): what it prints, whether the call is popped, whether earlier assignments of the
   same call are kept or undone, and whether a command file continues. The failing `assert` must
   behave exactly like the closest existing run-time failure, so USE gains no new failure mode;
   say which one and show it.
3. The syntax: `assert <Boolean expression>;` and a form with a message (pick one that reads like
   SOIL and parses unambiguously; justify it against PlusCal and OCL). A non-Boolean condition is
   a compile error with a message. An undefined condition fails like a false one (TLC's `Assert`
   fails on a non-TRUE value): show why that is the right choice.
4. Claims a test can check, each with model, command file and expected output: true condition
   (state unchanged, run continues, byte-identical transcript to the same model without the
   assert), false condition (the error text, names the condition and the message, the effect on
   state and on the rest of the command file), undefined condition, non-Boolean condition,
   keyword still usable as a name, assert inside `if`, `while` and a labelled statement.
5. The root of the change: the files and methods to touch (grammar, AST node, `MStatement`
   subclass, visitor or printer methods), the smallest change in plain words, and the existing
   test class or ShellIT pair to copy.

Try the change in a scratch copy under `$WORK`, run your claims on it, and save the tried diff as
`<evidence>/fix-1.diff`. Remember the CRLF line endings of USE's grammar and Java files.

## Done
`<evidence>/spec-assert.md` with the sections of the base brief, the measured outputs next to
it, and `<evidence>/fix-1.diff`. Report as the base brief says.
