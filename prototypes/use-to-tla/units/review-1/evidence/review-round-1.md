# Closing TLA+ check, unit review-1, round 1 (tla-reviewer, commit a1e233e)

Verdict: PASS, 0 blocking findings. All five claims of `scope-round-1.md` hold on the pinned jar.

## Non-blocking findings (issue kapp667/use4llm-plugins#200)
1. weak-check: `u8/project.py` (tlc mode) projects the loop toy without pc, so the boundary
   mutant gives the same 13 states as `Loop.tla`. The if toy (the mutant adds state `0,1,1`) and
   busy's `Inv_B_idle` catch it.
2. style: `u8/Busy.tla` hard-codes `if TRUE`, so its `Idle` cannot fail.
3. style: a refused view shows in `ops.tsv` only; the tlaops console still reads "0 refused".

## Runs behind the verdict
- Claim 1: `run-s5.sh` step 6b refuses the view and TLC reports `Inv_C_kSmall` violated.
- Claim 2: probes p1 (await reading a write of the same step), p2 (a local carried through an
  await), p5 (chained invented labels, an await in an else branch): "No error has been found",
  3 distinct states each. p4 (unlabelled while nested in ifs) is refused with its message.
- Claim 3: `run-u8.sh` ends with "U8 OK".
- Claim 4: the k + 7 judge gives `{0,0 0,7 1,0 1,7 2,0 2,7}` and is caught; a tie-flipped copy of
  `s1/Judge.tla` fails its ASSUME at line 40.
- Claim 5: `await_needs_no_label` gives 2 distinct states, no error. With `CHECK_DEADLOCK TRUE`,
  a deadlocking spec reports "Deadlock reached" without `-deadlock` and no error with it; a false
  ASSUME, an invariant and a temporal property are still reported with the flag.

Not reached: fairness when a branch is inlined at a run-through, operation parameters in the
guard of an await that is run through, a view combined with symmetry.
