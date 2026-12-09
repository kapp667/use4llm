# Fix: U6 translator, `0^0` in the size guard of `functions`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u6/.claude/skills/use-mode/briefs/brief-tla-translator.md`.

## Goal
A TLA+ spec generated from a USE model means what the transformed USE does. A blind check of
unit U6 found one divergence (finding 1 of `$SCRATCH/u6/review-1/review-round-1.md`; read only that
finding). The translator's guard for `s->functions(t)` computes `Cardinality(t) ^ Cardinality(s)`.
When both sets are empty, TLC stops with `0^0 is undefined`, while USE gives `Set{Map{}}`.
The proof is `$SCRATCH/u6/review-1/edge/e00.use` and its files.

## Do
1. In `Translator.java`, `case "functions"`, make the smallest change that gives `[{} -> t]`
   (`{<<>>}`) for an empty `s`, for example `s # {} /\ Cardinality(t) ^ Cardinality(s) > 65536`
   in the Assert's condition. Change nothing else.
2. Add the case to `analysis/phase-s/run-u6.sh`: a model whose invariant is
   `Set{1}->excluding(1)->functions(Set{'a'}->excluding('a'))->size() = 1` holds in USE's check
   and in TLC on the generated spec. Show the step failing on the code before step 1, then passing.
3. Run `forklock analysis/phase-s/run-u6.sh <out>` (exit 0, U6 OK); delete the output.
4. Append one 8-field row (class D2) to `tla-protocol-log.tsv`, newest last.
5. One commit on branch `u6-translator` in `$SCRATCH/w-u6`, LF kept, message ending with only
   `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` (use `git commit -F` if a hook
   blocks). Do not push.

Env: `source $SCRATCH/s3env.sh` (forklock on PATH; never nest it). USE_FORK is the fork with U6, built.

Report under 120 words: each step with its command and exit code, and the commit.

Budget: $0.8
