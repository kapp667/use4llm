# Translator unit U4a: `\/` and `\E` from USE's `either` and `with`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u4a/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedents are `prototypes/use-to-tla/units/u9a-process/` and `units/u9b-procedure/`
(briefs and evidence), and `analysis/phase-s/run-u9a.sh` and `run-u9b.sh`. Read the `tla-reference`
playbooks `.claude/skills/tla-reference/playbooks/pluscal.md` and `tla.md` on `either`, `with`,
`\/` and `\E` in a step action.

## What is new
USE now has the PlusCal statements `either S1 | S2 end` and `with v in S do T end` (S a Set),
inside a process step (fork PR kapp667/use4llm#44). The shell command `step p n m ...` takes one
choice per `either` and `with` met in the step, in order. A `with` numbers the elements of S in
the order that `?S` prints. An empty range, or a false `await` in the chosen branch, disables the
step with an explicit error, and the step is undone. The spec, claims and measured PlusCal probe
are in `$SCRATCH/u4a/evidence/`. Read `spec-u4a.md`: section 2 gives the semantics, section 6 what
the translator must write, and section 7 what stays refused. The probe is
`probes/Choice.tla`: TLC finds 7 distinct states with `Choice.cfg` (`Free = {1,2}`) and 3 with
`ChoiceOne.cfg` (`Free = {1}`). The USE toys and command files are in `claims/`. Do not open
`hidden/` or `fix-1.diff`.

## Your unit
This unit covers the roadmap section `### U4 Either, with and deterministic any`, rows `either/or`
and `with`, both sides. `CHOOSE` is U4b, so leave it out. Make the thinnest slice:
- In a process step, write `either` as one disjunct per branch. A branch that starts with
  `await c` adds the conjunct `c` to its disjunct. Write `with v in S do T end` as
  `\E v \in S : T'`. Generate the spec from the model, and never write it by hand.
- The U9a, U9b and U9c specs stay unchanged (`run-u9a.sh`, `run-u9b.sh` and `run-u9c.sh` must pass).
- Refuse with a message what the slice does not place, at least the forms in spec section 7.
  Never drop a construct.

Tick the roadmap boxes of these two rows and the protocol's U4a box only with their evidence, and
flip the inventory rows with a note. Append first the rows of `$SCRATCH/u4a/lead-log-rows.tsv` to
`tla-protocol-log.tsv` as they are, then one 8-field row per decision of yours.

## Checks (in addition to the shared ones)
Write the script `analysis/phase-s/run-u4a.sh <out>`, with its judges in `analysis/phase-s/u4a/`.
The spec's `Choice.tla` is the hand-written judge. The script asserts:
- for both configurations, TLC on the generated spec reaches the same set of states as the judge
  (7 and 3), and USE reaches that same set over every schedule and every choice up to a bound that
  covers the judge's states;
- broken variants built in the out dir, each of which changes a count: a generated spec with one
  `either` branch dropped, and a `with` reduced to its first element.

Add the step to `ci/tla-ci.sh` after `run-u9c.sh`. Run `run-u4a.sh`, `run-u9a.sh`, `run-u9b.sh` and
`run-u9c.sh` locally, each under `flock $SCRATCH/fork.lock`, and delete their output once they
pass. Do not run the full `tla-ci.sh`. The GitHub CI runs it on the PR.

Add one row to the README table for the unit folder `units/u4a-either/`. The lead creates that
folder at the close. Use the same columns as the other rows. Move U4a out of "What comes next".
`ci/readme-units.py` will check it once the folder exists.

## Where, overrides
- Worktree: `$SCRATCH/w-u4a`, branch `u4a-translator` (from origin/TLA+ 0b5a3a8). Commit there.
  Do not push.
- Env: `source $SCRATCH/s3env.sh`, then `export USE_FORK=$SCRATCH/use-u4a`. That checkout is the
  U4a fork head b269e5b, already built. Do not change its sources. `use -nogui -nr` reads stdin,
  so close it.
- Keep each file's line endings, and write new files with LF. If a run script patches a line that
  a Java file now holds twice, rename your copy. This happened twice in U9b.
- If a hook blocks a commit message in Bash, write it to a file and use `git commit -F`.
- If you stop at your budget, commit what passes and report what is left, step by step.

Budget: $6
