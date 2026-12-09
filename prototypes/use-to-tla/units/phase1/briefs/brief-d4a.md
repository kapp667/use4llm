# Unit D4a: invariants checked only when no call is open

## Goal
The USE to TLA+ prototype derives a TLA+ spec from a USE model, so an LLM gets formal
verification in an agentic flow where the USE model and the code stay linked. The transformed
USE (the fork) is the reference, not USE 7.5. A derived TLA+ spec is generated, never edited by hand.

This unit: in the translator's `tlaops` output, an invariant annotated `@tla(at="quiescent")`
is checked only in states where no call record is open (every record is idle or `done`). An
invariant without that annotation is checked in every state, as today.

## Where
- Worktree (branch `TLA+` of use4llm-plugins, already checked out, push guard active):
  `$P = $SCRATCH/proto-report`
- Code: `$P/prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/Ops.java`
  (invariants are written near line 301), and `Split.java` / `Settings.java` only if needed.
- Design: `$P/prototypes/use-to-tla/analysis/notation.md`, section "The design, in short" and
  "Checks on the cited facts" (invariant clauses accept annotations in USE's grammar).
- Prior units: `$P/prototypes/use-to-tla/analysis/phase-d/run-d2.sh`, `run-d3.sh`, and
  `$P/prototypes/use-to-tla/analysis/phase-d.md`. Follow their style.
- Env for the scripts: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork (`$USE_FORK`), only the translator and `analysis/`. Do not touch
`translator/scripts/results-diff.py` (untracked, not yours). Do not change TLA-PROTOCOL.md or
tla-protocol-log.tsv: the lead does.

## Probe and checks
Write a small labelled probe model in `analysis/phase-d/` whose invariant is broken between two
segments of one call and restored before the call is done (for example a transfer that debits
in one segment and credits in the next, with an invariant on the total). Then write
`analysis/phase-d/run-d4a.sh <out dir>`, which reruns from scratch and prints:

1. Without the annotation: TLC reports the invariant violated, with the trace's last state
   showing a record mid-call.
2. With `@tla(at="quiescent")`: TLC finds no error, and prints the distinct-state count.
3. A control: a variant whose call ends with the invariant still broken. With the annotation,
   TLC still reports the violation, in a state where no call is open.
4. The fork's USE accepts the annotated model (`check` or loading it prints no error), so the
   annotation is USE syntax, not a translator side channel.
5. `run-d2.sh` and `run-d3.sh` still give their numbers (run-d3.sh already runs run-d2.sh).
   An operation with no label and an invariant with no annotation are written as before.

If the fork's grammar refuses the annotation on an invariant, stop and report it: that would be a
change to USE, which needs the three-role method, not this unit.

## Done
`run-d4a.sh` exits 0 and prints checks 1 to 5 as described. Commit on `TLA+` (do not push), with
a message in idiomatic software-engineering English that ends with only
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. No local paths, session links or
personal data in committed files. Keep line endings as they are in each file. Add a short D4a
section to `analysis/phase-d.md` with the measured numbers.

## Report
Each step with its command and exit code; the numbers of checks 1 to 5; the commit hash and
`git show --stat`; every bug found and not fixed, one line each.
