# Coverage matrix: how far USE carries a TLA+ spec

The goal of the prototype is a TLA+ spec generated from a transformed USE model, never written by hand. `coverage.tsv` measures progress toward that goal. It has one row for each of the 14 notions of `gaps.md`. Run `python3 -I coverage.py` in this folder to check the table and print the score.

## How to read the matrix

Each row has four status columns. Each column answers one question, and each answer is `yes`, `partial` or `no`.

| Column | Question |
|---|---|
| `written_in_use` | Can the model author state the notion in USE itself, with no settings file? |
| `generated_in_tla` | Does the translator emit the matching TLA+ construct? |
| `checked_by_tlc` | Does a committed TLC run exercise the generated construct? |
| `judged_by_independent_probe` | Does a hand-written TLA+ or PlusCal spec, or the real USE shell, agree with the generated spec on a committed run? |

The rules are strict.

- `yes` needs a committed file that shows it. The repository-relative path is in `evidence`.
- `partial` says in `missing` what is not covered.
- Prose with no committed run counts as `no`. The claims of `gaps.md` labelled `[inferred]` or `[measured: Pn]` are in this class, because the probes P1 to P3 have no committed script.
- The transformed USE is the reference. A column that compares only against stock USE does not count as an independent judge.

## The score

A `yes` is worth 1 and a `partial` is worth 0.5. Four columns for 14 notions give 56 points. `coverage.py` prints the current score and the count per column; this note does not copy them, so it cannot go stale. The matrix scored 25.0 of 56 when it was first written, before unit D4b.

The pattern is clear. The translator and TLC reach far, but the model rarely says what the spec needs. Ten notions have no form in the model. Some live in the settings file, which USE does not read, and others exist nowhere. Only notions 4 (labels) and 12 (invariants, with `@tla(at="quiescent")`) are written in USE. Notion 13 is partial since unit D4b: the refinement switch is a settings line, not part of the model.

## The three cheapest notions to close next

The ranking follows the cost classes of `gaps.md`, with the value to the goal for each.

1. **Fairness (notion 10).** Cost class annotation, one file (`Ops.java`).
   - Needs: the translator reads `@tla(fair="weak")` or `"strong"` on an operation, and emits `WF_vars` or `SF_vars` in `Spec`. USE already accepts the annotation.
   - Check: on a counter model, TLC proves `<>(n = 2)` with the annotation and finds a stuttering counterexample without it. A hand-written TLA+ spec of the same counter gives the same two verdicts. Commit the run script and its printed numbers.
   - Value: this is the first liveness evidence, and it is the precondition for notion 11.
2. **Environment (notion 8).** Cost class annotation, about 3 files (`Settings.java`, `Ops.java`, `Shell.java`).
   - Needs: `@tla(env)` on an operation and `@tla(domain="0..2")` for argument values, read by the translator in place of the `step` and `domain` lines.
   - Check: a model with annotations only gives a spec that `diff` shows equal to the spec of the same model with today's settings file. The civstat run in `translator/results/ops-civstat.tsv` gives the same TLC counts on both.
3. **Constants, bounds and symmetry (notion 14).** Cost class annotation, plus a small evaluator change for a strict shell mode, about 3 files.
   - Needs: `@tla(objects="3", symmetry="true")` on a class and `@tla(bound="0..3")` on an attribute.
   - Check: the annotated model gives the same TLC state count as the settings directives. For symmetry, the count must match the hand-written `CivstatSym.tla` run in `ops-probe/README.md`.

Closing these three turns the `written_in_use` column from `no` to `yes` for notions 8 and 14, and adds the first rows to the `judged_by_independent_probe` column for notion 10. It also removes three uses of the settings file. The next candidate is notion 9 (frame, a `modifies` annotation), which has the same cost class and needs a contract-only operation to become a step.

## Where gaps.md is out of date

`gaps.md` predates units D1 to D4a. Its notion 4 says SOIL has no label, and it plans `@tla(holds=...)` for invariants, which became `@tla(at="quiescent")`. The matrix follows the committed runs, not the inventory.
