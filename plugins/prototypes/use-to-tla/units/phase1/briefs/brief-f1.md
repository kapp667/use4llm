# Unit F1: Split keeps the meaning of one call, over generated bodies

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE and never written by hand. The
transformed USE (the fork) is the reference. `Split` rewrites a labelled operation into a
segment model (one operation per segment, a call record with `pc` and the locals). Today its
correctness rests on three hand-picked probes (`birth`, `incBy`, `bump`). This unit checks its
promise over generated bodies:

> For one call with no other call running, running the segment model's segments in order until
> `pc = 'done'` ends in the same object state (attributes and links of the model's own classes)
> as running the original labelled operation as one call in the fork's USE, and the same
> postcondition verdict.

## Where
- Worktree: `$SCRATCH/cov`
  (branch `tla-split-check`, from `TLA+` at 472836e). Commit there; do not push.
- Read: `prototypes/use-to-tla/analysis/notation.md` (the rules of Split),
  `analysis/phase-d.md` (what Split handles and refuses), `analysis/phase-d/run-d3.sh` (how
  the fork's USE home and the translator are built and run, and how a trace is replayed),
  `translator/plugin/src/org/tzi/use/plugin/tla/Split.java` (read only).
- Reuse the model generator of the `verify-label-transparency` skill of the use4llm fork:
  `$SCRATCH/tla-use/.claude/skills/verify-label-transparency/`
  (read it; copy or adapt what you need into this worktree, do not change the fork).
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change any file under `translator/plugin/` (another agent works on `Ops.java` on another
branch), nor `TLA-PROTOCOL.md`, `tla-protocol-log.tsv` or `analysis/coverage.*`.

## What to build
`prototypes/use-to-tla/analysis/phase-f/split-check.sh <out dir> [seeds]` (default 30 seeds),
plus a generator in the same folder. For each seed:
1. Generate a model with one class, two or three Integer or Boolean attributes, and one
   operation whose body mixes assignments, `declare` locals, `if` (with and without labels
   in a branch), `while` with a label, labels at top level, and a postcondition with `@pre`,
   within what `phase-d.md` says Split handles. Keep loops bounded (a counter local).
2. Run `tlaops` on it (`calls C::o 1`). If Split refuses, count it as `refused` with the
   message; a refusal of a body the notes say is handled is a failure.
3. In the fork's USE: create the object and its attribute values, call the original operation
   once (the fork runs a label as its inner statement), and print the attributes.
4. In the fork's USE, on the segment model: the same object, then the entry and each segment
   operation in the order `pc` dictates, until `pc = 'done'`, and print the same attributes
   and the postcondition verdict.
5. Compare. Print one TSV row per seed: seed, labels, segments, result (`agree`, `differ`,
   `refused`), detail.

Then a control that must fail: a broken copy of Split in a scratch location (for example one
that drops the last statement of a segment, or swaps two segments), built and run the same
way, must give `differ` on some seeds. The script runs the control and asserts it fails.

## Done
`split-check.sh` exits 0 when every seed agrees or is refused for a reason the notes list, and
the control gives at least one `differ`. Commit the generator, the script, and
`analysis/phase-f.md` (under 60 lines: the promise, the scope of the generator, the numbers,
what the generator does not cover). Message in idiomatic software-engineering English ending
with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. No local paths, session
links or personal data in committed files. LF line endings.

## Report
Each step with its command and exit code; the TSV summary (agree / differ / refused counts,
and the control's counts); the commit hash and `git show --stat`; every bug in Split found and
not fixed, one line each with the seed that shows it.
