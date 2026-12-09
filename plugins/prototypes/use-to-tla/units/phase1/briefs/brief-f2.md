# Unit F2: Split survives a repeated `e@pre`

## Goal
The USE to TLA+ prototype generates a TLA+ spec from a transformed USE model. Its `Split` stage
must handle what its notes say it handles, or refuse with a message; it must never crash.
Bug: when two postconditions read the same `e@pre` text, `tlaops` runs out of heap in
`Split.rewrite` (`Split.java` near line 592, called from `callClass`) and writes nothing.
`analysis/phase-d.md` says each distinct `@pre` text gets one field, so this case is in scope.

## Where
- Worktree: `$SCRATCH/cov`
  (branch `tla-split-pre`, from `TLA+` at fcfd791). Commit there; do not push.
- Code: `prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/Split.java` only.
- Smallest repro: `analysis/phase-d/incby.use` plus `post again: self.n >= self.n@pre`, with
  `calls Register::incBy 1`.
- The gate: `analysis/phase-f/split-check.sh` and `analysis/phase-f/split_check.py`. Today
  `split_check.py ... <seeds> repeat-pre` shows the bug on seeds 2, 6 and 8 of 8.
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change any other file under `translator/plugin/`. Do not change TLA-PROTOCOL.md, the
log or `analysis/coverage.*`.

## Steps
1. Reproduce the crash on the smallest repro and find the root cause (the first place the
   state goes wrong, not where it crashes).
2. Fix it in `Split.java` with the smallest change.
3. Make repeated `@pre` part of the default generator in `split_check.py`, so the gate covers
   it from now on (keep the `repeat-pre` argument working or remove it, your call; say which).
4. Run `analysis/phase-f/split-check.sh <out> 30` and `analysis/phase-d/run-d4b.sh <out>`
   (it runs d4a, d3 and d2). Both must exit 0 with the earlier numbers (D2 208/257/45, D3 incby
   200, bump 15, reuse 6, once 4, D4a 3/14/6, D4b racy 179 / fixed 45 / broken 6). Also show the
   smallest repro now translates and its call agrees with USE.
5. Update the bug line in `analysis/phase-f.md`.

## Done
One commit, message in idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. LF line endings, no local paths.

## Report
Root cause (file, method, line) in one sentence; each step with its command and exit code; the
split-check counts; the commit hash and `git show --stat`; other bugs found, one line each.
