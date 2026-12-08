# Translator unit U6: `s->functions(t)` as TLA+'s `[S -> T]`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u6/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedent is `prototypes/use-to-tla/units/u5-map/`, with
`analysis/phase-s/run-u5.sh`. Read the `tla-reference` playbook
`.claude/skills/tla-reference/playbooks/tla.md` on function sets.

## What is new
USE now has `s->functions(t)` on two Sets: the set of all total Maps from `s` to `t` (fork `TLA+`
with U6). Read `$SCRATCH/u6/evidence/spec-u6.md` sections 2 and 3 in full: the table of
section 2 is the translation, and its two measured facts are binding. `s->functions(t)` is
`[s -> t]`, so `->exists(f | e)`, `->forAll(f | e)` and `->includes(m)` over it become
`\E f \in [s -> t] : e`, `\A f \in [s -> t] : e` and `m \in [s -> t]`. TLA+ has no undefined
value: a `functions` call whose sets can hold an undefined element must be refused with a message
or guarded, never written as a bare `[s -> t]`. The judge is
`$SCRATCH/u6/evidence/probes/FunSet.tla` (with `.cfg` and `.out`) over the model
`$SCRATCH/u6/evidence/funset.use`. Do not open `$SCRATCH/u6/evidence/hidden/` or `fix-1.diff`.

## Your unit
Make the thinnest slice: `functions` wherever `Translator` writes OCL expressions (invariants,
`Init`, SOIL operation bodies), with the U5 Map translation for its elements. Refuse with a
message what the slice does not place. Never drop a construct.

Flip the probe `noform:function_set_exists` and the inventory row `function set [S -> T]` with a
note, only with evidence. Tick the roadmap's U6 boxes and the protocol's U5-then-U6 box, only with
their evidence. Append one 8-field row per decision to `tla-protocol-log.tsv`.

## Checks (in addition to the shared ones)
Write `analysis/phase-s/run-u6.sh <out>`, with its judge copied into `analysis/phase-s/u6/`. It
asserts:
- on a model with a Map attribute and an invariant or a step guard that uses
  `s->functions(t)->exists(...)` (or `forAll`, `includes`) over a 2-element domain, USE's verdicts
  and TLC's verdicts on the generated spec agree in every reachable state, and the generated
  spec's distinct state count equals the judge's. TLC prints a function on `1..n` as a sequence;
  parse both forms;
- an invariant that holds in USE holds in TLC, and one that fails in USE's `check` fails in TLC;
- a broken variant built in the out dir changes a verdict: `[s -> t]` replaced by a set that
  misses one function, or by the partial functions.

Add the step to `ci/tla-ci.sh` after `run-u5.sh`. Run `run-u6.sh` and `run-u5.sh` locally, each
as `forklock <command>` (never nested), and delete their output once they pass. Do not run the
full `tla-ci.sh`; the GitHub CI runs it on the PR.

Add one row to the README table of USE additions for `functions` and `units/u6-functions/` (the
lead creates that folder at the close), and move U6 out of "What comes next".

## Where, overrides
- Worktree: `$SCRATCH/w-u6`, branch `u6-translator` (from plugins origin/TLA+). Commit there.
  Do not push.
- Env: `source $SCRATCH/s3env.sh` (puts `forklock` on PATH). `USE_FORK` is the fork with U6,
  already built. Do not change its sources. `use -nogui -nr` reads stdin, so close it.
- Keep each file's line endings, and write new files with LF.
- If a hook blocks a commit message in Bash, write it to a file and use `git commit -F`.
- If you stop at your budget, commit what passes and report what is left, step by step.

Report under 300 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $4
