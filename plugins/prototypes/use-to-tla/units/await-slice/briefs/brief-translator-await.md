# Translator unit for the minimal `await` slice: SOIL `await cond` to PlusCal `await`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-await/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` there is
`$SCRATCH`.
The closest precedent, same shape: `prototypes/use-to-tla/units/u3b-goto/` (briefs and evidence),
its script `analysis/phase-s/run-u3b.sh` and judge `analysis/phase-s/u3b/`. The pool of call
records of `@tla(calls)` (`Settings.java`, `phase-g.md`, `run-g1`) already models several open
calls, each with its own `pc`.

## What is new
USE now has a minimal `await cond` (fork branch `TLA+`, in `USE_FORK`). Spec, with the exact
semantics, shell output and error texts:
`$SCRATCH/await/evidence/spec-await.md`
(its toy model and command files are in `claims/` next to it: `pc.use`, `toy.cmd`).
In short: `await cond` is a top-level statement of an operation body, a label on it is allowed.
When `cond` is false, the call blocks, leaves the call stack and is kept as blocked call N. The
shell command `resume N` continues it only when `cond` holds, to its next await or its end;
`resume` lists the blocked calls. The user is the scheduler: any order of starts and resumes is
allowed, as TLC explores every interleaving.

## Your unit
This unit settles whether USE reaches the same states as PlusCal's `await`. Row `PlusCal
await/when` of the inventory TSV (probe `noform:await` today): replace the probe with a real
probe model under `analysis/tla-inventory/probes/`, make it flip to `generated`, and set
`use_evaluates` to `yes` with the fork commit as evidence, noting that `await` is top-level only
until unit U8. Then tick the protocol's `Minimal await slice` box only with its evidence, update
the roadmap's U8 section to say what the slice already gives and what U8 still adds, and append
one 8-field log row.

## The change
Check first how the translator handles an `MAwaitStatement` today (dropped, refused or a crash)
and say which in the report. In a body that goes through `Split`, an `await cond` starts a
segment, and `cond` is a conjunct of that segment's guard, so a call whose condition is false
cannot take its step, as PlusCal's `await` does. An `await` the translator cannot place is refused
with a message; never drop one.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-await.sh <out>`. Judge in `analysis/phase-s/await/`: a hand-written
PlusCal spec of the spec's toy model, a producer and two consumers on one buffer, with `await`.
Assert:
- USE, the generated spec and the judge reach the same set of states, projected onto the same
  variables. For USE, enumerate every schedule of starts and `resume N` commands up to a stated
  bound with generated command files, run them in as few batches as possible, and collect the
  states USE prints; the bound must cover every state TLC reaches in the judge;
- with the producer removed, TLC reports a deadlock in both the generated spec and the judge,
  and USE leaves the consumers blocked;
- the broken variant (the translator drops the `await` conjunct, patched in a copy of the source
  in the out dir) reaches a state the judge forbids (a consumer takes from an empty buffer), so
  the comparison fails.
Add the step to `ci/tla-ci.sh` like `run-u3b.sh` and run the whole `tla-ci.sh` once at the end,
in the background (about 12 minutes).

## Where, overrides
- Worktree: `$SCRATCH/w-await`,
  branch `await-translator` (from origin/TLA+). Commit there; do not push.
- Env: `source $SCRATCH/s3env.sh`.
  Build `USE_FORK` once with `mvn -q -o package -DskipTests` inside a flock as the shared brief
  says; do not change its sources. `use -nogui -nr` reads stdin: close it.
- Keep each file's line endings, and new files LF.

Budget: $5
