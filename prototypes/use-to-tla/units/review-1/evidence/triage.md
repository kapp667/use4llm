# Triage: fixes from the first blind TLA+ review (kapp667/use4llm-plugins#195, #196, #197)

Owner rule (2026-12-07): when the closing review of a unit finds a TLA+ conformance weakness,
the unit is reopened until the weakness is fixed. The first review found three, in U8 and in
phase S. This unit reopens them.

## #195: a VIEW next to an invariant (class D2)

- Decision: the translator never writes `VIEW` in a configuration that also checks an
  `INVARIANT`. When a model declares a view and an invariant, it refuses the model with an
  ERROR that names both, as it already does for a view next to a liveness property. If an
  existing probe, phase-S model or test declares both, the translator instead writes two
  configurations, the invariants without the view and the view without the invariants, and the
  run scripts check the invariants on the first.
- Ambition at stake: never wrong in silence. TLC identifies states with the same view, so an
  invariant on a variable the view drops goes unchecked and TLC prints "No error has been
  found" (measured by the reviewer on s5 with `inv kSmall: self.k < 2`).
- Skill kept: `tla-reference` playbook `tlc.md` rule 6.
- Proof: the reviewer's repro (s5 counters, a view on `n`, `inv kSmall`) gives the ERROR or a
  violation, never "No error has been found".
- Reversal criterion: a roadmap construct needs TLC to check an invariant under a view, and the
  invariant reads only variables the view keeps.

## #196: an await that holds is not a step boundary (class D2)

- Decision: a call runs through an `await` whose condition holds, with no state in between, as
  USE does. Only a false await stops the call at the await, and that blocked state is visible.
  This narrows the U8 row "as PlusCal with a label right before the await" to the blocked case.
- Ambition at stake: the transformed USE is the reference. USE's `check` shows 0 failures on
  `busy := true; await true; busy := false` with `inv idle: not busy`, and TLC reports
  "Invariant Inv_B_idle is violated" on a state USE never shows (measured by the reviewer).
- Oracle that moves: the U8 judge and the comparison in `analysis/phase-s/u8/project.py`, whose
  filter on intermediate states hid the extra state.
- Skill kept: `tla-reference` playbook `pluscal.md` (where a step boundary falls).
- Proof: `run-u8.sh` compares every state, with no filter, and a broken variant that keeps the
  boundary fails.
- Reversal criterion: a USE command shows the state between the statements before a holding
  await and the await itself.

## #197: two checks that cannot fail (no decision, a fix)

- `run-s5.sh` step 3 counts states under the view, so a judge with `k' = k + 7` passes. The
  check must fail on that judge.
- `analysis/phase-s/s1/Judge.tla` gives its result only through TLC's Java override of
  `SortSeq`. The judge must mean the same with the module's own definitions.
