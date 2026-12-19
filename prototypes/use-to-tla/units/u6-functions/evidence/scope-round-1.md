# Scope: unit U6, check round 1

Worktree: $SCRATCH/w-u6 (commit 8e5ceeb). Translator diff: `git diff origin/TLA+ HEAD -- prototypes/use-to-tla/plugin`.
Artifacts: `prototypes/use-to-tla/analysis/phase-s/run-u6.sh`, `analysis/phase-s/u6/` (judge `FunSet.tla` and its model), probe `funset:function_set_exists`.
Env: `source $SCRATCH/s3env.sh` (forklock on PATH). Run as `forklock analysis/phase-s/run-u6.sh <out>`; never nest forklock. USE_FORK is the fork with U6, built.
Scratch: $SCRATCH/u6/review-1. Write your findings there as review-round-1.md.

## Claims of the unit
1. `s->functions(t)` in a USE model is `[s -> t]` in the generated spec, and it holds exactly the total functions from `s` to `t`, as USE's result does.
2. `->exists(f | e)`, `->forAll(f | e)` and `->includes(m)` over it are `\E f \in [s -> t] : e`, `\A f \in [s -> t] : e` and `m \in [s -> t]`, and each gives USE's verdict in every reachable state of the toy model; the generated spec and the hand-written judge reach the same states.
3. An undefined element in `s` or `t` gives `Undef`, where USE gives undefined, and a result past 65536 maps is an explicit TLC error, where USE gives an evaluation error; neither is a silent value.
4. An empty domain gives `{<<>>}` and an empty range gives `{}`, as in USE.
5. A form the slice does not place is refused with a message, never dropped.
6. A broken translation (a set that misses one function, or one that adds partial functions) changes a verdict of `run-u6.sh`.
