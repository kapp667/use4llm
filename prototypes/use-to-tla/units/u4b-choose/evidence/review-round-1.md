# U4b blind TLA+ pass, round 1

## Findings, most severe first

### 1. `blocking` / `wrong-silently` — Translator.java:575-580
Claim 1 writes `S->any(x | p)` on a Set as a deterministic `CHOOSE` with no refusal and no
warning row. `CHOOSE e \in S : P` names one fixed value (tla.md rule 7), and it is not the value
USE's `any` returns. A model that USE's own `check` accepts therefore generates a spec TLC
rejects, with `0 refused`.

Minimal model (`.../u4b/review-1/pd/pick.use`), one invariant added to the unit's toy shape:

    inv pickDep: Set{17, 33, 100}->any(x | x > 1) = 33

Commands (USE home and jar of the unit's own run):

    java -jar <use>/lib/use-gui.jar -nogui -nr pick.use c.cmd     # !create, !setup, check
    java -jar <use>/lib/use-gui.jar -nogui -nr pick.use g.cmd     # tlaops model gen
    java -cp $TLA2TOOLS tlc2.TLC -workers 1 -config UseOps.cfg UseOps

Output:

    checking invariant (1) `Pool::pickDep': OK.
    checked 1 invariant in 0.010s, 0 failures.
    tlaops: 1 operations translated, 0 refused, 1 checks, written to gen
    Error: Invariant Inv_Pool_pickDep is violated by the initial state:

The unit's own step 6 measures the same divergence (`{17, 33, 100}: USE any 33, TLC CHOOSE 17,
different`), but prints it as a note. The note is in the script, not in the translator's output:
nothing in the generated spec, in `ops.tsv` or in the `tlaops:` line tells a reader that this
expression may mean something else than USE. Claim 4 excludes the *pick* from the comparison, yet
the unit still ships a translation whose `check` verdict differs from USE's with no refusal.

### 2. `weak-check` — u4b/Pick.tla:13, 16-17
`AnyGt1(S) == IF \E x \in S : x > 1 THEN CHOOSE x \in S : x > 1 ELSE Undef` is, token for token,
the translator's new rule. The judge shares the translator's choice function, so it cannot
disagree with the generated spec about which element is picked; the 8-state agreement of step 4
is agreement on the pick-independent projection only. The two `ASSUME`s are tautologies of
`AnyGt1`'s own definition (they restate `CHOOSE`'s TLA+ semantics, which is worth checking on the
jar, but they test nothing about USE). A judge that modelled `any` as `\E x \in S : p /\ n' = x`
would be independent and would over-approximate.
Proof it is the same text: `git diff ca83ce5 83f555c -- '*Translator.java'` against Pick.tla:13.

### 3. `weak-check` — u4b/Pick.cfg:6 and generated `UseOps.cfg` (`CHECK_DEADLOCK FALSE`)
Both sides switch deadlock checking off, so a guard mistranslated into a disabled action would
still give "No error has been found". The exact state-set equality of step 4 against USE's 27
schedules (8 states, measured) covers this unit, so this is not blocking.
`grep -c '^INVARIANT' UseOps.cfg` = 7, `13 distinct states found`, `No error has been found`.

### 4. `style` — u4b/Pick.tla:29
`Spec == Init /\ [][Next]_vars` is dead: `Pick.cfg` drives TLC with `INIT`/`NEXT`, so `Spec` and
any fairness it could carry are never used. No liveness property is checked, which matches the
unit's claims.

### 5. `style` — run-u4b.sh:57
`grep -qE 'IF \\E v_[0-9]+ \\in .* = TRUE THEN CHOOSE v_[0-9]+ \\in .* = TRUE ELSE Undef\)'` uses
greedy `.*` on a single line, so it can match the guard of one `any` and the `CHOOSE` of another.
A spec where the two were not paired could still pass this grep.

## What I verified as sound
- `run-u4b.sh <out>` exits 0, all 8 steps pass (full log in `run.log`).
- The mutant of step 8 fails for the right reason: `CHOOSE x \in S: P, but no element of S
  satisfied P.` — tla.md rule 22. The guard is necessary and the broken variant breaks what the
  unit claims.
- `Undef` handling: `bagNone`, `bagUndefined`, `emptyMatch`, `okDefined`, `member`, `picked` all
  hold in USE (108 checks, 0 failures) and under TLC. `elems(BAG, r)` = `DOMAIN r` matches claim 1
  and `Bag{1,2,2}->any(x | x > 1) = 2`.
- USE prints the empty match as `null : OclVoid` and `isUndefined()` as `true`; the generated spec
  and the judge give `Undef` in the same states `({},U,A)` and `({1},U,B)`.
- The sequence path is byte-identical to `ca83ce5`.

## Read / not reached
Read: the whole unit diff, `Translator.java` `any`/`elems`/`isSeq`, `pick.use`, `Pick.tla`,
`Pick.cfg`, `project.py`, `run-u4b.sh`, the generated `UseOps.cfg`, tla.md rules 7, 22, 23.
Not reached: whether a bag's TLA+ representation can ever carry a count of 0 (which would put a
non-member in `DOMAIN`); `select` at Translator.java:483 restricts the domain, other bag
operations I did not check — `unproved`. I did not run the inventory probes beyond
`op_choose_any_set`, nor SANY separately (TLC parsed every module).

BLOCKING: 1
