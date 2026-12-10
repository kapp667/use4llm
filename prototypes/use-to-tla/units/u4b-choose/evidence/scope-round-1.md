# Scope: unit U4b

Checkout: `$SCRATCH/w-u4b`,
branch `u4b-translator`, commit `83f555c` (the unit is `git diff ca83ce5 83f555c`).
USE is unchanged: OCL's `S->any(x | p)` as the fork `TLA+` a3138cc evaluates it.
Env: `source $SCRATCH/s3env.sh`.
`USE_FORK` is that fork head, already built.
Your scratch folder: `$SCRATCH/u4b/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`.

## What the unit claims
1. The translator writes `S->any(x | p)` on a Set or a Bag as `Undef` when `S` is undefined or no
   element satisfies `p`, and otherwise as `CHOOSE v \in S : p`. For a Bag, the range is its
   domain. The sequence path is unchanged.
2. For every property whose value does not depend on which matching element is picked, USE and
   TLC on the generated spec give the same value. This holds in each state of the toy `u4b/pick.use`.
3. `run-u4b.sh` shows that USE, the generated spec and the judge `u4b/Pick.tla` reach the same
   states. It shows that an empty match gives `Undef` on all three. It shows that a variant
   without the guard makes TLC fail.
4. The unit does not claim that USE and TLC pick the same element. The script prints that
   comparison as a note.

Known and tracked, do not report again: use4llm issues 35 to 45, plugins issues 198 to 216.
