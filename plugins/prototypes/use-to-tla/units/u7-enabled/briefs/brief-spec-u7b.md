# Spec writer: unit U7b, a failing step in `oclIsEnabled()` (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.

## Goal
USE must never report success wrongly: every answer is right, or an explicit error. The
transformed USE is the reference and a hand-written PlusCal probe is the independent judge. A
TLA+ spec generated from a USE model must mean what the transformed USE does.

## What is decided
U7 (fork `TLA+` b2e2bc0) added `p.oclIsEnabled()`. Its spec is
`$S/u7/evidence/spec-u7.md` (`$S` = `$SCRATCH`).
Section 2 says a step that fails for a reason other than "disabled" makes `oclIsEnabled()` an
explicit error. A blind review showed this disagrees with the generated spec in silence:
`$S/u7b/evidence/review-round-1.md`, with its scripts in `$S/u7b/evidence/review-scripts/`.
The decision, class D4, is in `$S/u7b/evidence/triage.md`. Read it in full: `oclIsEnabled()`
counts a step that fails and is undone as disabled, so it gives `false`. This matches `step p`,
which refuses and undoes a failing step, and the translator's `Fail`, which TLA+ reads as no
transition. Do not reopen the decision. Report a fact that meets its reversal criterion.

## Your task
Write the amendment as `$S/u7b/evidence/spec-u7b.md`, in the shape of spec-u7.md, only for what
changes:
- today's behavior, measured on the fork at `$S/use-u7b` (detached at origin/TLA+ b2e2bc0),
  for the reviewer's failing variant and for "either fails | runs" and "either runs | fails";
- the required behavior as claims with input and expected shell output. Cover: a failing step
  is `false`; a choice list that fails while another runs gives `true` whatever their order; an
  undefined `p` still gives undefined; the refusal while an operation call or step is open is
  unchanged; state, positions, history and undo stack are left as they were after a failed trial;
- the existing ShellIT pairs (t242 to t247) whose expectation this changes, with the line;
- the root cause (file, method, line) and the smallest fix.
Try the fix in a scratch copy (not `$S/use-u7b`), run the repro, and save the tried diff as
`$S/u7b/evidence/fix-1.diff`. Check it against TLC on a small PlusCal probe of the failing
variant in `$S/u7b/evidence/probes/`, so the judge and USE agree.

Build and run the fork under `$S/forklock <command>`; never nest it. Correct ShellIT command:
`mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
`source $S/s3env.sh` for `TLA2TOOLS`. Do not open `$S/u7/evidence/hidden/`.

Report under 250 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $3
