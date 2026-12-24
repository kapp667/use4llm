# Unit D4b: the refinement property

## Goal
The USE to TLA+ prototype derives a TLA+ spec from a USE model, so an LLM gets formal
verification in an agentic flow where the USE model and the code stay linked. The transformed
USE (the fork) is the reference, not USE 7.5. A derived TLA+ spec is generated, never edited by
hand, and the author keeps one USE model, never a second hand-written atomic copy.

This unit: `tlaops` also writes a refinement property stating that the split spec (labels
honoured) implements the atomic spec of the same USE model (every label ignored, each call one
step). TLC checks it as a `PROPERTY`. This is criterion 7 of `analysis/notation.md`:

> The refinement check fails for the racy `birth` and holds for the version that computes
> `free` in `write`.

## Where
- Worktree (branch `TLA+` of use4llm-plugins, checked out, push guard active):
  `$P = $SCRATCH/proto-report`
- Code: `$P/prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/` (`Ops.java`,
  `Split.java`, `TlaOpsCommand.java`, `Settings.java`). Unit D4a, the commit just before yours,
  added `@tla(at="quiescent")`; keep it working.
- Design: `analysis/synthesis.md` section "Refinement (rank 3)", variant A: TLC checks
  `Split => Atomic!Spec`; `analysis/gaps.md` section 13; `analysis/notation.md`.
- Probes: `analysis/phase-d/birth-labelled.use` (racy: `free` computed in the entry segment,
  written in `write`), its settings, and `run-d2.sh`, `run-d3.sh`, `run-d4a.sh`, `analysis/phase-d.md`.
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork, only the translator and `analysis/`. Do not touch
`translator/scripts/results-diff.py`. Do not change TLA-PROTOCOL.md or tla-protocol-log.tsv.

## Design constraints
- Both specs come from the one USE model in one `tlaops` run: the atomic spec is the same
  model with labels ignored (the translator's existing one-step path). Write it as its own
  module, and in the split spec `Atomic == INSTANCE <module> WITH ...` plus a property
  `Refines == Atomic!Spec`, listed in the cfg as `PROPERTY`.
- The refinement mapping: object state maps to itself; a call record maps to the abstract
  record that is still idle until the concrete call reaches `done`, then done (or the
  mapping the design notes justify better: say which and why). Steps that change no mapped
  variable are stuttering steps. State in `analysis/phase-d.md` which bodies this mapping is
  sound for (for example: object writes only in the last segment) and what the translator
  does with other bodies: refuse with a message, or write no property, never a silent wrong one.
- Prefer a settings switch (for example a `refines atomic` line) or always-on; pick the
  lighter one and say why.

## Checks
Write a second probe, `birth` computing `free` inside the `write` segment, and
`analysis/phase-d/run-d4b.sh <out dir>`, which reruns from scratch and prints:

1. Racy `birth`, `calls Person::birth 2`: TLC reports the refinement property violated,
   with the trace length. Replay that trace in the fork's USE as run-d2.sh does, or say why a
   behaviour-property trace cannot be replayed that way.
2. The fixed `birth`: TLC finds no error, checking the property, with the distinct-state count.
3. A broken control: a deliberately wrong mapping or abstract spec (for example the atomic
   spec's call writing a different name) must make check 2 fail. Run it in the script.
4. `run-d2.sh`, `run-d3.sh` and `run-d4a.sh` still give their numbers.

## Done
`run-d4b.sh` exits 0 and prints checks 1 to 4. Commit on `TLA+` (do not push), message in
idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. No local paths, session links or
personal data in committed files. Keep each file's line endings. Add a D4b section to
`analysis/phase-d.md` with the measured numbers and the soundness limits of the mapping.

## Report
Each step with its command and exit code; the numbers of checks 1 to 4; the commit hash and
`git show --stat`; every bug found and not fixed, one line each.
