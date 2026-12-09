# Scope: unit U5, check round 1

Worktree: $SCRATCH/w-u5 (commit b89140a). Translator diff: `git diff origin/TLA+ HEAD -- prototypes/use-to-tla/plugin`.
Artifacts: `prototypes/use-to-tla/analysis/phase-s/run-u5.sh`, `analysis/phase-s/u5/` (judge `MapAttr.tla` and its model), probes `map:map_literal` and `map:map_type`.
Env: `source $SCRATCH/s3env.sh` (forklock on PATH). Run as `forklock analysis/phase-s/run-u5.sh <out>`; never nest forklock. USE_FORK is the fork with U5, built.
Scratch: $SCRATCH/u5/review-1. Write your findings there as review-round-1.md.

## Claims of the unit
1. A Map-valued attribute of a USE model is a TLA+ function in the generated spec, and its value equals USE's in every reachable state of the map model; the generated spec and the hand-written judge reach the same 12 values.
2. A Map literal is its pairs joined by `@@`, and a repeated key keeps its last value, as in USE.
3. `put(k, v)` is `(k :> v) @@ m`: it adds a new key and replaces an existing one, as in USE.
4. `get(k)` on a key in the map is `m[k]`; on a missing key it is `Undef`, where USE gives undefined; it is never a TLC error or a silent value.
5. `keys()` is `DOMAIN m`, and map equality is function equality, as in USE.
6. A Map operation or form the slice does not place is refused with a message, never dropped.
7. A broken translation (`put` as `EXCEPT` alone, or a `put` that drops the old keys) changes a verdict of `run-u5.sh`.
