# Scope: unit U7, review round 1

Worktree: $SCRATCH/w-u7 (commit c4443d0). Translator diff: `git diff origin/TLA+ HEAD -- prototypes/use-to-tla/plugin`.
Artifacts: `prototypes/use-to-tla/analysis/phase-s/run-u7.sh`, `analysis/phase-s/u7/` (judge `Lock.tla`, `Lock.cfg`, model `lock.use`, `states.cmd`, `project.py`).
Env: `source $SCRATCH/s3env.sh`. Run the script as `forklock analysis/phase-s/run-u7.sh <out>`; never nest forklock.
Scratch: $SCRATCH/u7/review-1

## Claims of the unit
1. In an invariant, USE's `p.oclIsEnabled()` is written as TLA+ `ENABLED` of process p's step action, and its value equals USE's value in every reachable state of the lock model.
2. The hand-written judge `Lock.tla` and the generated spec reach the same 9 distinct states, with the same `ENABLED` values per process in each.
3. A done process, a process whose await is false, and a process whose every `either` branch is disabled give FALSE; a step that runs for only one choice gives TRUE.
4. `oclIsEnabled()` that the slice does not place (outside an invariant, on a class with subclasses, on a process with a refused step) is refused with a message, never dropped.
5. A broken translation (`TRUE` for `ENABLED`, or `ENABLED` of one label step only) changes a verdict of `run-u7.sh`.
