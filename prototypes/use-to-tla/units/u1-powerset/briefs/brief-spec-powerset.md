# Spec writer: the OCL collection operation `powerset()` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug: there is no issue to read. The spec measures today's behaviour and
states the required behaviour as claims.

## Where
- `<worktree>` = `$SCRATCH/use-powerset`
  (branch `feat-ocl-powerset`, at the fork's `origin/develop`). Read only; change nothing there.
- `<evidence>` = `$SCRATCH/u1/evidence`
- `$WORK` = `$SCRATCH/u1/work`
- USE home with `etc/`: `$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`

## Goal
The forks give an LLM formal verification in an agentic flow, where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written TLA+ probe is the independent judge. USE
must never report success wrongly: every answer is right, or an explicit error. This unit adds
`s->powerset()`, the equivalent of TLA+'s `SUBSET s`: the set of all subsets of `s`. It is unit
U1 of the roadmap (`prototypes/use-to-tla/analysis/roadmap.md`, section U1, branch `TLA+` of
use4llm-plugins). It is built on the fork's `develop`, so it can land there unchanged.

## What the spec must settle, by measurement
1. Today: `Set{1,2}->powerset()` is refused (show the text), and a model with an operation or
   attribute named `powerset` still parses and runs; that must keep working.
2. The typing: on which collection kinds it is defined (Set surely; say for Bag, Sequence,
   OrderedSet whether to refuse with a compile error or to define it, justified against TLA+
   where SUBSET applies to sets only), the result type (`Set(Set(T))`), the element type of an
   empty set literal, and how a collection containing undefined, or an undefined receiver,
   behaves (follow what the closest existing collection operation does, for example `flatten`
   or `product`, and show it).
3. Size: the result has 2^n elements. Say what USE must do for a large n (an explicit error, not
   a hang or a silent truncation, when it cannot build the set); pick a measured limit or
   justify none.
4. Claims a test can check, each with input and expected shell output: `Set{}`, `Set{1}`,
   `Set{1,2}` (`Set{Set{},Set{1},Set{2},Set{1,2}}`, in USE's own printing order), a set of
   objects, use inside `exists`/`forAll`/`select`, composition (`powerset()->size()`,
   `powerset()->includes(Set{1})`), the refused kinds, undefined, and the name still free.
5. The root of the change: the files and methods (probably one standard operation in
   `StandardOperationsCollection.java` and its registration), the smallest change in plain
   words, and the existing test class to copy.

Try the change in a scratch copy under `$WORK`, run your claims on it, and save the tried diff as
`<evidence>/fix-1.diff`. Keep the line endings of each file you touch (some USE files are CRLF).

## Done
`<evidence>/spec-powerset.md` with the sections of the base brief, the measured outputs next to
it, and `<evidence>/fix-1.diff`. Report as the base brief says.
