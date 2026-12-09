# Triage U7: TLA+'s `ENABLED` in USE

- Decision: a new OCL operation on process objects, `p.oclIsEnabled() : Boolean`. It is true when process `p` can take a step now: some list of choices runs the step on a copy of the current state with no failure and without blocking at an await. It means `ENABLED W(p)`, with `W` the process action of `p`'s class. It stands in invariants, `?` queries and shell statements. It is refused with an explicit error while an operation call or a process step is open, so in an `await`, a pre or postcondition, a SOIL body or a query operation.
- Class: D4 (language and evaluator semantics, reversible before `TLA+` reaches `develop`).
- Ambitions at stake: USE never reports success wrongly. The generated `ENABLED` means what USE does. No model of the corpus changes behaviour.
- Oracle: TLC on `probes/Lock.tla` prints `ENABLED W("p1")` and `ENABLED W("p2")` in each of its 9 distinct states (`probes/states.txt`). `claims/states.cmd` reaches all 9 in USE and prints the same values (`claims/out-try-states.txt`).
- Forms rejected:
  - `enabled self.lock.acquire()` over an operation's precondition (the roadmap form). A process operation cannot have a pre or postcondition (`ASTModel.java:128`), so it says nothing about a step. A step is disabled by an `await`, an empty `with` range or an `either` whose branches are all disabled, none of which is a precondition. An operation called with `!` is not an action of the generated `Next`, so there is no `ENABLED` to judge it against.
  - A prefix keyword `enabled p`. It needs a grammar rule and a new token, and `enabled` is a natural attribute name (`claims/ident.use`). As a keyword it would break such models outside the corpus. `oclIsEnabled` follows `oclIsNew` and needs no grammar change.
  - Both forms. The second adds nothing TLC judges.
  - A shell command `enabled p`. It puts nothing in the model, so the translator has nothing to write.
  - Reading only the await at the head of the label. It is wrong for `either` and `with`: in state (Crit, Acq) only choice list `1 3` runs.
- Refinement: the trial skips the `refines atomic` check. `ENABLED` is of the action in `Next`, and refinement is a separate `PROPERTY`.
- A step that fails for another reason (a runtime error, a refusal) makes `oclIsEnabled()` an explicit error, never `false`. TLC reports an error there too.
- Proof: `USE_HOME=<use-7.5.0> claims/run.sh <use-gui.jar> claims/lock.use claims/states.cmd`. Compare each `-> Tuple{p1=..,p2=..,n=..,free=..}` line with the row of `probes/states.txt` for the same pc, n and free.
- Safety fact (blast radius): `oclIsEnabled` appears in no file of the corpus, and the only other change marks the two "disabled" failures with an unchanged message. Level 4: `mvn -pl use-core test` (449 tests) and ShellIT (253 tests) pass on the tried diff. The U4a claims `errors.cmd` and `empty.cmd` give byte-identical output on base and try.
- Reversal: reverse this decision if the translator unit cannot name the process action of an object, or if a later unit needs `ENABLED` of one label rather than of the whole process. Then add a label argument, `p.oclIsEnabled('Crit')`, on the same trial.
