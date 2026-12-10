# Translator unit U8: SOIL `await` at any depth of one body

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u8/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` there is
`$SCRATCH`.
The closest precedent, same shape and the code you extend: `prototypes/use-to-tla/units/await-slice/`
(briefs and evidence), its script `analysis/phase-s/run-await.sh` and judge
`analysis/phase-s/await/`, and the `Await` node and `Guard` element in `Split.java`.

## What is new
USE's `await` may now stand anywhere in one operation body (fork branch `TLA+`, in `USE_FORK`):
an `if` branch, a `while` body, a nested block, labelled or not. It is a step boundary there, as
PlusCal with a label right before the await: a false await stops the call at it, the statements
the step ran before it stay, and `resume N` runs on from just after it, so an enclosing `while`
re-tests its condition. An `await` in a `for` is a compile error. A call that blocks inside
another call stays a runtime error. Spec, with the semantics, the PlusCal probes the spec writer
measured (`probes/`) and the expected states of a loop toy:
`$SCRATCH/u8/evidence/spec-u8.md`.

## Your unit
Roadmap section `### U8 Await`. Today `Split` refuses an await that is not a top-level statement.
Make it translate every await USE accepts: each await starts a segment of its own, as a label
there would, and its condition guards that segment's step; the segment structure inside `if`,
`while` and nested blocks follows what the translator already does for a label in those places
(U3b, #193). An await it cannot place is refused with a message; never drop one. Tick the
roadmap's U8 boxes and the protocol's `Phase 2, U8` box only with their evidence, and append one
8-field log row. The inventory row `PlusCal await/when` is already `yes`: update its note, which
says the await is top-level only until U8.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u8.sh <out>`. Judge in `analysis/phase-s/u8/`: a hand-written PlusCal
spec with a label before each await, of the spec's loop toy (a consumer that loops on an await in
a `while`, a producer) and of an await in an `if` branch. Assert:
- USE, the generated spec and the judge reach the same states, projected onto the same variables,
  using the comparison rule of the spec's section 2 for the judge's intermediate label states. For
  USE, enumerate every schedule of starts and `resume N` up to a bound that covers every state of
  the judge, in as few batches as possible, as `run-await.sh` does;
- the broken variant (a copy of the source in the out dir where the resumed segment restarts the
  `while` body after the await instead of re-testing the loop condition, or drops the guard) reaches
  a state the judge forbids or misses one it reaches, so the comparison fails.
Add the step to `ci/tla-ci.sh` after `run-await.sh` and run the whole `tla-ci.sh` once at the end,
in the background (about 13 minutes).

## Where, overrides
- Worktree: `$SCRATCH/w-u8`,
  branch `u8-translator` (from origin/TLA+). Commit there; do not push.
- Env: `source $SCRATCH/s3env.sh`.
  Build `USE_FORK` once with `mvn -q -o package -DskipTests` inside a flock as the shared brief
  says; do not change its sources. `use -nogui -nr` reads stdin: close it.
- Keep each file's line endings, and new files LF.

Budget: $4.5
