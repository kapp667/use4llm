# Fix for unit U4b: `any` on a Set must not be wrong in silence

Goal: a TLA+ spec generated from a USE model means what the transformed USE does, or it stops with an explicit error. It is never wrong in silence.

## The blocking finding (measured by the blind TLA+ pass)
Today the translator writes `S->any(x | p)` on a Set or a Bag as a guarded `CHOOSE`
(`Translator.java` near lines 575 to 580, commit 83f555c). `CHOOSE` names one fixed element, and it
is not always the one USE's `any` returns. Take the model with
`inv pickDep: Set{17, 33, 100}->any(x | x > 1) = 33`:
- USE's `check` accepts it.
- `tlaops` translates it with 0 refused.
- TLC reports `Invariant Inv_Pool_pickDep is violated by the initial state`.

The reproduction is in `$S/u4b/review-1/pd/` and `$S/u4b/review-1/round-1.md`, finding 1.

## The decision (D2, the lead's)
The translator keeps the guarded form, but the `CHOOSE` applies only when exactly one element matches. With
several matches, TLC must stop with an explicit error that names the reason. Write it as:

    LET r == S IN IF r = Undef THEN Undef
    ELSE LET m == {v \in elems : (p) = TRUE} IN
      IF m = {} THEN Undef
      ELSE IF Cardinality(m) = 1 THEN CHOOSE v \in m : TRUE
      ELSE Assert(FALSE, "any with several matches: USE and TLC may pick different elements")

`EXTENDS` must then hold `FiniteSets` and `TLC`, if the prelude does not already. With one match,
USE and TLC agree by definition. With several, the user gets an explicit TLC error instead of a
verdict.

## Do
1. Change the translation in `Translator.java` as above. Keep the sequence path unchanged.
2. Change the unit's toy `analysis/phase-s/u4b/pick.use` and judge `u4b/Pick.tla`, so that:
   - the judge no longer copies the translator's rule. Model a one-match `any` as the unique
     element, for example `CHOOSE x \in S : p /\ \A y \in S : p(y) => y = x`, or by
     enumeration. Finding 2 of `round-1.md` describes the problem;
   - the reachable states keep at least one one-match `any` and one empty match, and the three
     sources still reach the same states.
3. Add to `run-u4b.sh`:
   - the `pickDep` model from `$S/u4b/review-1/pd/`. Assert that USE accepts it and that TLC stops
     with the "several matches" error, not an invariant verdict;
   - a broken variant: the translation without the `Cardinality` guard. On `pickDep`, TLC then
     reports the invariant violated. That shows the guard is what removes the silent verdict.
   Keep the existing broken variant without the `IF` guard.
4. Update the inventory note and the README line of U4b. They must say that `any` with several
   matches gives an explicit TLC error. Append one 8-field log row, class D2, to
   `tla-protocol-log.tsv` for this decision, with `units/u4b-choose/evidence/review-round-1.md`
   as evidence.
5. Run `run-u4b.sh` and `run-u4a.sh` under `flock $S/fork.lock`, expect exit 0, and delete their
   output. Do not run the full `tla-ci.sh`.
6. Make one commit on top of 83f555c in `$S/w-u4b` (branch `u4b-translator`). Keep line endings
   LF. End the message with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. If a
   hook blocks the message in Bash, write it to a file and use `git commit -F`. Do not push.

`$S` is `$SCRATCH`. Env:
`source $S/s3env.sh`. Do not change the USE fork.

Report under 200 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $1.8
