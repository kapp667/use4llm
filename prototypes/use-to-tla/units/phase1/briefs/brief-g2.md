# Unit G2: fairness on a labelled operation is never dropped in silence

## Goal
The USE to TLA+ prototype generates a TLA+ spec from a transformed USE model and is never
wrong in silence: it writes what the model says, or refuses with a message. Unit G1 found that
`@tla(fair="weak")` on a labelled operation (one that `Split` rewrites into segments, run by
`calls="N"`) is dropped with no message: no fairness row in `ops.tsv`, no `WF_` in
`UseOps.tla`, cfg unchanged. Cause, read by G1: `Ops` reads `fair` on the segment model, where
`Split` has dropped the annotations of the original operation (`Ops.java` near 178-183 and
300-313). The run script of G1 patches `/\ WF_vars(Next)` into `Spec` by hand, which breaks the
rule that the spec is never edited by hand.

Fix it so that fairness on a labelled operation reaches the spec, per caller: weak fairness
of each call record's segment steps, `\A r \in <records> : WF_vars(<the steps of record r>)`
(or `SF_` for strong), matching PlusCal's `fair process`. Say in the notes why this is the
right form, and what a fairness over the whole step would miss (G1's note says it is weaker).
Two smaller gaps from G1, same files, fix them too if each takes a few lines:
- a refusal names the settings directive (`use calls Bank::transfer N`) where the model uses
  the annotation (`calls="N"`): name both forms;
- `translator/scripts/replay.py compare` judges an invariant marked `@tla(at="quiescent")` in
  every state, so it reports a disagreement mid-call where TLC's guard holds: judge it only
  where no call is open, as TLC does.

## Where
- Worktree (branch `TLA+`, push guard active):
  `$P = $SCRATCH/proto-report`
  The branch will have G1 merged in (`analysis/phase-g/`) before you start; check `git log`.
- Code: `translator/plugin/src/org/tzi/use/plugin/tla/` and `translator/scripts/replay.py`.
- Notes: `analysis/phase-e.md` (E1 fairness), `analysis/phase-g.md` (the gaps).
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork, `TLA-PROTOCOL.md`, the log or `analysis/coverage.*`.

## Checks
1. Remove the hand patch from `analysis/phase-g/run-g1.sh`. It must exit 0 with the
   generated spec alone: liveness holds with `fair`, fails without it, and the replay of the
   racy trace now agrees on every verdict.
2. A two-caller probe that tells per-caller fairness from whole-step fairness, if one exists
   in this model family; if none can, say why.
3. `analysis/phase-e/run-e1.sh` and `run-e2.sh` (and the E3 script, if it is on the branch)
   exit 0 with their numbers, and `analysis/phase-f/split-check.sh <out> 30` exits 0.

## Done
One commit on `TLA+` (do not push), message in idiomatic software-engineering English ending
with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. LF, no local paths.
Update the gaps section of `analysis/phase-g.md`.

## Report
Root cause in one sentence; each step with its command and exit code; the numbers of checks
1 to 3; the commit hash and `git show --stat`; every bug found and not fixed, one line each.
