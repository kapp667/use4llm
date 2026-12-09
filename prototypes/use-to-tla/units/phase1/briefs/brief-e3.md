# Unit E3: no silent empty output, then the initial state written in the model

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE alone and never written by
hand. The transformed USE (the fork) is the reference; USE's own run of the model, or a
hand-written TLA+ spec, is the independent judge. The translator is never wrong in silence:
it writes a spec, or refuses with a message.

Two small parts, one commit each, in this order.

### Part 1: `tlaops` writes nothing and says nothing
Report from a previous unit: with a minimal settings file (no leading comment line, no
`invariants` line), `tlaops <model> <settings> <out>` wrote no file and printed only
`tlaops: <file name>`. Reproduce it on `analysis/phase-d/incby.use` with a settings file of one
line, `calls Register::incBy 1`, find the root cause, and fix it so the run either writes the
spec or refuses with a message. Add the repro to a check script (new or existing). If it does
not reproduce, say so with the exact commands you tried, and skip to part 2.

### Part 2: `Init`
Today `InitState` has no objects; objects appear only through `step new` steps (coverage row 2
scores 1 of 4). Read `analysis/gaps.md` section 2 for the design. Build:
- an annotation `init="<C::op>"` in the model-level `@tla(...)` (the E2 mapping in
  `analysis/phase-e.md` says what is on the model), naming an operation with a SOIL body that
  builds the initial state (creates objects, sets attributes, inserts links);
- `Init == st = <the state after that body>`, derived by the translator from the model (by
  the same statement translation as an action body, or by running the body in the USE system
  the plugin sees; say which and why). The pools of `objects` must still bound what `new`
  steps can add. Refuse what you cannot translate, with a message.
- the settings-file form, if the E2 rule "every directive has both forms" requires it.

USE must not change its answers: the fork loads the annotated model and `check` prints the same
as without the annotation.

## Where
- Worktree (branch `TLA+`, push guard active):
  `$P = $SCRATCH/proto-report`
- Code: `$P/prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/`
- Notes: `analysis/gaps.md` section 2, `analysis/phase-e.md` (E1, E2), `analysis/coverage.md`.
- Prior runs to keep passing: `analysis/phase-e/run-e2.sh` (it runs run-e1.sh, which runs
  run-d4b.sh and down to run-d2.sh) and `analysis/phase-f/split-check.sh <out> 30`.
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork, `TLA-PROTOCOL.md`, the log, `analysis/coverage.*` or
`translator/scripts/results-diff.py`.

## Checks for part 2
`analysis/phase-e/run-e3.sh <out dir>`, from scratch, asserting each verdict:
1. A probe whose init body creates two objects, sets attributes and inserts a link: TLC
   reports exactly 1 initial state, and that state equals the state the fork's USE reaches by
   running the same operation once on an empty system (compare objects, attributes, links).
2. With an invariant that the init state breaks, TLC reports it violated at state 1.
3. An init body the translator cannot handle is refused with a message and no spec.
4. A model without `init` gives byte-identical output to before (reuse E2's pairs), and
   `run-e2.sh` and `split-check.sh 30` exit 0 with their numbers.

## Done
`run-e3.sh` exits 0. Two commits on `TLA+` (do not push), messages in idiomatic
software-engineering English ending with only
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. LF, no local paths. Add an E3
section to `analysis/phase-e.md` with the root cause of part 1, the notation, the numbers.

## Report
Part 1's root cause (file, method, line) or the non-reproduction; each step with its command
and exit code; the numbers of checks 1 to 4; both commit hashes and `git show --stat`; every
bug found and not fixed, one line each.
