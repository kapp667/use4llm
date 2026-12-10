# U4a blind pass, round 1

No blocking finding. The judge is faithful hand-written PlusCal, and the generated spec's
projected state set equals it exactly.

## Proved good

- `u4a/Choice.tla` is a real PlusCal probe, independent of the translator. Its committed
  `BEGIN/END TRANSLATION` block is byte-identical to what the pinned jar produces:
  `java -cp $TLA2TOOLS pcal.trans -nocfg Choice.tla; diff Choice.orig.tla Choice.tla` -> no
  output ("IDENTICAL"). `A(self)` is one atomic label with `\/ /\ x > 0 /\ x' = x-1 \/ /\ x' = x+2`
  and `\E v \in Free \ held`, which is PlusCal's `either`/`with` (pluscal.md: a label block is one
  action; `with v \in S` is `\E v \in S`, empty `S` gives no successor).
- TLC on the judge: `Choice.cfg` 7 distinct, `ChoiceOne.cfg` 3 distinct, "No error has been
  found". Both match a hand trace of the PlusCal semantics, so the counts in claim 4 are the
  right numbers.
- Generated spec (built translator, `tlaops model` on `u4a/choice.use`, 0 refused): `either` is
  `( {b1} ) \cup ( {b2} )` with the branch await as `IF cond = TRUE THEN c0 ELSE Fail`; `with` is
  `IF r_22 = Undef THEN {Fail} ELSE IF r_22 = {} THEN {Fail} ELSE UNION {... : e_23 \in r_22}`;
  the step is `\E r \in x.r : r # Fail /\ st' = r.s`. TLC: "No error has been found", 21 states
  generated, 13 distinct, projecting (project.py) to exactly the judge's 7:
  `0,{},A,A 1,{1;2},Done,Done 2,{1},A,Done 2,{1},Done,A 2,{2},A,Done 2,{2},Done,A 4,{1;2},Done,Done`.
- TLC configuration is sound: `CHECK_DEADLOCK FALSE` next to an explicit `Terminating` stuttering
  disjunct on both sides, no symmetry, no VIEW, no liveness property, so no VIEW/symmetry hazard.
  `ASSUME InitRun # Fail` guards an empty `Init`; `Init` is a single state and TLC generated 21
  states, so "No error has been found" is not vacuous.

## Findings

1. `weak-check` `translator/.../Ops.java:1330` (`sstmt`, `with`) and `:1241` (`await` with
   `inChoice > 0`): the await condition and the `with` range are evaluated against the threaded
   configuration, i.e. after assignments earlier in the same step. PlusCal evaluates a label's
   `await` and a `with` range on the pre-state of the label. Claim 1's "This means PlusCal's
   `either` and `with`" therefore holds only when no assignment in the same step precedes them.
   Proof: in the generated `Body_Worker_run_A` the range reads `c_19.s` (after the `either`),
   while the judge's `A(self)` conjoins `x > 0` and `\E v \in Free \ held` on unprimed state. The
   probe never separates the two (the await heads its branch; the range reads `free`/`held`,
   which the `either` does not assign). This matches USE, so the hypothesis is not at risk; it is
   a gap in the probe, not a defect.
2. `weak-check` `u4a/project.py:66` and `run-u4a.sh:84-89`: the compared numbers are projected
   counts. The generated spec has 13 distinct TLC states (the history variable `last` carries
   `pre |-> st`); `free` and `Worker::p` are also dropped. Right for this claim, but the script
   prints "7 states" where TLC says 13, which reads as TLC's count.
3. `weak-check` `u4a/project.py:51,65` and `:30`: the three sources order the two workers' `pc`
   differently (USE `sorted(pcs)`, TLC dumps in domain order). The reachable 7-state set is
   symmetric under swapping the two `pc` entries, so a mis-ordering between sources could not be
   caught here.
4. `style` `Ops.java:990` (`nd && !(op.cls() instanceof MClass k && process(k) != null)`): the
   guard tests the class, not the operation. A non-process operation of a process class holding
   `either` is neither refused nor emitted. Proof: `choice.use` with `helper() begin either
   self.p.x := 7 | self.p.x := 8 end end` added to `Worker` ->
   `tlaops: ... 2 operations translated, 0 refused`, and no `Run_Worker_helper` in `UseOps.tla`.
   No behaviour is lost (such an operation is no step and no call), but the inventory's "either
   outside a process step ... is refused with a message" reads wider than what holds.

## What I read, what I did not reach

Read: `run-u4a.sh`, `u4a/{choice.use,Choice.tla,Choice.cfg,ChoiceOne.cfg,project.py}`, the
`git diff 0b5a3a8..ce44734` of `Ops.java` and `Split.java`, the two inventory rows,
`playbooks/pluscal.md` rules on label atomicity and `with`.
Not reached (budget): `run-u4a.sh` end to end; the two mutant translators (`unproved`; by hand
they give 6 and 5 projected states, both != 7, so the comparison would fail as claimed); the
generated `ChoiceOne` configuration; the USE side (`step p n m`, the refusal transcripts for
`either` outside a process step and for a label or `goto` in a branch) - I read the code paths
(`Split.endsInside`, `Ops.operation`, `Ops.step`, `Ops.call`) but ran none of them.
`ci/tla-refs.sh` was not run; the pinned jar was used directly for every command above.

BLOCKING: 0
