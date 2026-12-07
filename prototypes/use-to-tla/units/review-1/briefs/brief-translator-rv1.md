# Translator unit review-1: fix the weaknesses the first blind TLA+ review found

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-rv1/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.

## Why
The goal: a TLA+ spec generated from a USE model means what the transformed USE does, or the
translator refuses the model with a message. It is never wrong in silence. A blind review of the
prototype found three weaknesses. The owner's rule: a unit with a weakness is reopened until it is
fixed. This prototype exists to decide one hypothesis, so code quality does not matter here. What
matters is that each generated spec and each check tells the truth.

## Inputs
- The issues: `gh api repos/kapp667/use4llm-plugins/issues/195`, `/196`, `/197` (read the body).
- The reviewer's evidence and repros: `$SCRATCH/tlarev/` (`view/`, `aw/`, `s5v/`, `sortseq/`).
- The lead's decisions, which you apply: `$SCRATCH/rv1/evidence/triage.md`.
- The playbooks of `.claude/skills/tla-reference/` (`tlc.md`, `pluscal.md`, `tla.md`).

## Your unit
1. #195. Apply the triage's decision in the translator (`Ops.java`, around `configKey` and
   `cfg()`). Check first whether any probe, phase-S model or test declares both a view and an
   invariant, and pick the form the triage gives for that case. Add the reviewer's repro as a
   check in `run-s5.sh`: it must give the ERROR or the violation, never "No error has been found".
2. #196. Apply the triage's decision in `Split.java` (around lines 51-56 and 377): a call runs
   through an `await` that holds, and stops only at a false one. Fix the U8 judge in
   `analysis/phase-s/u8/` to model the same thing in hand-written PlusCal, and make
   `analysis/phase-s/u8/project.py` compare every state, with no filter that hides a state one
   side reaches and the other does not. Add the reviewer's `busy` model as a case. Check whether
   `run-await.sh` and its judge have the same filter or boundary, and fix them the same way.
   The broken variant of `run-u8.sh` must now include one that keeps the extra boundary, and it
   must fail.
3. #197. Make `run-s5.sh` step 3 fail on a judge with `k' = k + 7`, and show that it does with a
   broken variant built in the out dir. Make `analysis/phase-s/s1/Judge.tla` give its result
   without relying on TLC's Java override of `SortSeq`, and show that it still agrees.
4. Playbooks. In `.claude/skills/tla-reference/playbooks/pluscal.md`, add a rule that PlusCal needs
   no label before an `await`, with an example that `check.sh` runs. In `tlc.md`, fix rule 13 so
   it states plainly what `-deadlock` turns off and when it is harmless (the reviewer misread
   it). In `.claude/agents/tla-reviewer.md`, raise the report limit from 400 to 700 words.
   `check.sh` must print its pass line.
5. Append one 8-field log row per decision of the triage (class D2) to
   `prototypes/use-to-tla/tla-protocol-log.tsv`, and update the U8 and phase-S notes in
   `roadmap.md` and the inventory if they describe the old behaviour. Do not tick or untick other
   boxes.

## Checks
The shared brief's checks, with `run-s5.sh`, `run-s1.sh`, `run-await.sh` and `run-u8.sh` as your
unit scripts, plus the regression scripts. Run the whole `ci/tla-ci.sh` once at the end, in the
background (about 13 minutes), and delete each step's output folder once it passes: the disk
is small.

## Where, overrides
- Worktree: `$SCRATCH/w-rv1`, branch `fix-review-1` (from origin/TLA+). Commit there; do not push.
- Env: `source $SCRATCH/s3env.sh`. The fork in `USE_FORK` is built at `TLA+`; rebuild it only if
  its jar is missing, inside the flock. Do not change its sources. `use -nogui -nr` reads stdin:
  close it.
- If a fix needs a change to USE itself, stop that part, refuse it in the translator with a
  message, and report it.
- Keep each file's line endings, and new files LF. One commit, or one per issue.

## Report
The shared brief's report, plus for each issue: the before and after output of its repro.

Budget: $7
