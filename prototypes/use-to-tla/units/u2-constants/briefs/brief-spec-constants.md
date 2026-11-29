# Spec writer: model constants and `assume` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Where
- `<worktree>` = `$SCRATCH/use-constants`
  (branch `feat-model-constants`, at the fork's `origin/develop`). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u2/evidence`
- `$WORK` = `$SCRATCH/u2/work`
- USE home with `etc/`: `$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`

## Goal
The forks give an LLM formal verification in an agentic flow, where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written TLA+ probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error. This unit adds
model constants and assumptions, the equivalent of TLA+'s `CONSTANT N` and `ASSUME P(N)`: a
model declares named constants of a type, with assumptions over them; their values are given
when the model is loaded or run; every OCL expression of the model may read them; a value that
breaks an assumption is refused with an explicit error. It is unit U2 of the roadmap
(`prototypes/use-to-tla/analysis/roadmap.md`, section U2, branch `TLA+` of use4llm-plugins).
It is built on the fork's `develop`, so it stays compatible with it.

## What the spec must settle, by measurement
1. Today: show that USE has no model constants (what a model writes instead today: a class
   with one object, a derived attribute, or a literal) and that `constants` and `assume` as
   names (attribute, operation, class) parse today and must keep parsing.
2. The syntax: where in the `.use` file the declarations go (after `model M`), the form
   (for example `constants N : Integer, K : Set(Integer)` and `assume N > 0`, or one block),
   which types are allowed (start small: Integer, Boolean, String, and sets of them; say what
   is refused and with which message), whether a default value may be written, and how an
   expression reads a constant (bare name `N`), with name clashes against attributes,
   variables and `self` settled by measurement of how USE resolves names today.
3. How values are given: pick the smallest mechanism that fits USE and an LLM driving it in
   batch, for example a command-line option, a shell command before any state change, or a
   default in the model; say what happens when a constant has no value (explicit error at
   the first read, or at load), and whether a value can change after objects exist (it must
   not: TLA+ constants are fixed for a behaviour).
4. Assumptions: when they are checked (when the values are set), the error text naming the
   assumption, that a model whose assumption fails runs nothing further, and how `info model`
   prints constants and assumptions so that the printed model reloads.
5. Claims a test can check, each with model, commands and expected output: a constant read in
   an invariant, a pre- and postcondition, an operation body and a `?` query; a true and a
   false assumption; a missing value; a type error in a value; a name clash; the names still
   free as identifiers; `info model` round trip.
6. The root of the change: the files and methods (grammar `USEBase.gpart`, the model AST and
   `MModel`, the evaluation context that resolves names, the shell or `Options` for values),
   the smallest change in plain words, and the existing test classes to copy.

Keep it the smallest design that a TLA+ `CONSTANT`/`ASSUME` maps to one-to-one. Try the change
in a scratch copy under `$WORK`, run your claims on it, and save the tried diff as
`<evidence>/fix-1.diff`. Keep the line endings of each file you touch (some USE files are CRLF).

## Done
`<evidence>/spec-constants.md` with the sections of the base brief, the measured outputs next
to it, and `<evidence>/fix-1.diff`. Report as the base brief says.
