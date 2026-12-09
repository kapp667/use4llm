# USE to TLA+ prototype: report

Throwaway. Local only, nothing was pushed. Date: 2026-11-26.

## Question

Is a deterministic translator from a USE model to TLA+ feasible and faithful? Should it be written in Java?

## Answer

Yes on the tested subset, and in Java. Every measurement below is reproducible.

## 1. Invariants (Java translator, `translator/`)

A USE plugin (`tla <dossier>`) translates the model and the current state of the session. For each state (the initial state and 20 mutations), USE and TLC give the value of each invariant, globally and per object. A script compares them.

Coverage: 701 of 831 invariants translated, including 48 of 50 in probe P. Without the probe, 653 of 781. The other 130 are refused with the name of the construct (`results/translation-coverage.tsv`).

Agreements, in agreements/disagreements format (`results/evidence.tsv`):

| State source | Models | Distinct invariants | inv true | inv false | obj true | obj false | obj undefined |
| --- | --- | --- | --- | --- | --- | --- | --- |
| W, witnesses accepted by USE | 6 | 17 | 301/0 | 56/0 | 600/0 | 46/0 | 13/0 |
| W-, witnesses rejected by USE | 21 | 325 | 6119/0 | 696/0 | 29302/0 | 1381/0 | 342/0 |
| V, ModelValidator solutions | 19 | 36 | 546/0 | 210/0 | 476/0 | 95/0 | 135/0 |
| P, probes written for the test | 1 | 48 | 382/0 | 626/0 | 2480/0 | 1197/0 | 499/0 |

Without duplicates across W, W- and V, this makes 357 distinct invariants in 37 models.

The comparison can fail. The 11 planted bugs introduced into the translator are all detected, with 72 to 5 351 disagreements each (`results/mutants.tsv`). Four of them (`div`, `select`, `collect`, `if`) are detected only by the P probes.

Model checking form: on the initial state, TLC reports no violation exactly when USE judges every invariant true, in 47 cases of 47. On a violating state, the reported invariant is false for USE in 35 cases of 35.

Disagreements found and then resolved (`results/disagreement-log.tsv`):
- a translator bug (`including` and `excluding` on undefined values);
- a bug in parsing the TLC output;
- two TLC limits, the stack size and lazy evaluation.

Size: about 900 lines for the translator, plus the plugin and the scripts.

## 2. Operations (hand-written probe, `ops-probe/`)

`civstat` was translated by hand with fixed rules. A SOIL body becomes an action, everything it does not affect stays `UNCHANGED`, `pre` becomes the guard and `post` is checked with `@pre`.

- TLC finds that `birth()` allows two persons with the same name. USE confirms it on the replayed path.
- A deliberately broken operation body is detected at step 4.
- With 5 persons, TLC explores 22.7 million states in 6 min 27 s. With symmetry, it explores 215 729 in 10 s.

## 3. What the USE model does not say

- **When the invariants must hold.** Right after `new`, an object has undefined attributes.
- **The environment.** How many objects, which values, and which operations the environment can call.

A settings file is therefore needed, like the bounds of the ModelValidator. The translator stays deterministic: its output depends only on the model and on this file.

## 4. Why Java

The USE XMI export contains no invariants. It writes operation bodies as plain text. Another language would have to rewrite:
- the USE parser, about 4 300 lines of grammar;
- the type checking and the desugaring: implicit `collect`, the Set, Bag and OrderedSet types, default role names, and operation redefinition.

It would need USE as a reference anyway.

## 5. Limits

- **The oracle corpus tests invariants very little.** The evidence comes mostly from W-, from V and from probes written for the test.
- **Not translated:**
  - operations, pre/post and SOIL (apart from the hand-written probe), state machines, and a real `Next`;
  - structural constraints (multiplicities, composition);
  - reals, tuples, and qualified, derived or `subsets` associations;
  - integer overflow.
- **The internal order of USE.** USE iterates over sets in Java hash order. Constructs where this order is visible, such as `any`, are refused.
- **TLC performance** depends on how the TLA+ is written. Object identifiers must become model values to benefit from symmetry.

## 6. USE bugs found and reported

- https://github.com/kapp667/use4llm/issues/1 : copying a state writes the derived values into the original state.
- https://github.com/kapp667/use4llm/issues/2 : `assert valid invs` always crashes.

## Rerun

- `bash translator/all.sh` (about 27 min on 4 cores).
- `cd ops-probe && java -cp ../tools/tla2tools.jar tlc2.TLC -config sym-5.cfg CivstatSym`

## 7. B series: units B1 to B3 (2026-11-26)

The run outputs stay outside the repository. Only the summary TSV files are here. Section 1 and the README stated 653 of 781 invariants translated. That is the corpus without probe P. With it, `translation-coverage.tsv` says 701 of 831, and the B1 baseline gives this figure again.

### B1. Objects become model values

- Change (`TlaCommand`): each object is a TLC model value `O_<nom>`, declared as a `CONSTANT`. `ObjName` returns the USE name for display. A function is written as a balanced tree of `@@`.
- Baseline, on the code from before: 0 disagreements, 10 error checks, 11 of 11 planted bugs detected, in 28 min 48 s. `evidence.tsv`, `agreement.tsv` and `mutants.tsv` are identical to the committed files.
- First attempt after the change: 105 disagreements, all on t101 (5 967 objects), value "missing". Cause: SANY runs out of memory during level checking. With declared constants, each node of a chain of n `@@` keeps the set of constants it contains, which is about n²/2 entries. Fixed by the balanced tree (D5 in `disagreement-log.tsv`). The evaluation of t101 goes from 25 s to 10 s.
- After: 0 disagreements. The files `evidence`, `agreement`, `disagreements`, `errors`, `refusals`, `constructs`, `translation-coverage` and `mutants` are byte-for-byte identical to the baseline, and so are the verdicts in `mc.tsv`.
- Symmetry: `UseMCSym` reuses `UseMC` with `SYMMETRY Permutations(...)` over the objects of one class in S0. TLC accepts it and returns the same verdict as without symmetry on 23 models. With strings in place of model values, TLC refuses ("Symmetry function must have model values as domain and range"). Three cases failed because the chosen class was too large: TLC builds the n! permutations, and 31 objects exhaust the memory. The generator now picks a class of 2 to 6 objects. When rerun, these three cases pass or no longer have a symmetry module.
- After B3, the final code regenerates the invariant modules of the 202 corpus cases. They are byte-for-byte identical to those of the B1 run.

### B2. The settings file

Shape (one directive per line, documented at the top of `Settings.java`):

- `objects C n`: a pool of n model values for class C;
- `domain T v...`: the arguments of type T (`'texte'`, integers, `a..b`, `true`, `#littéral`, `undefined`, and `objects` for a class);
- `param C::op p v...`: the domain of a parameter;
- `step new C`, `step call C::op`, `step new C call op` (grouping into a single step);
- `invariants every-state`, `after-calls` or `after C::op...`;
- `skip <nom>`: an invariant, a postcondition or a multiplicity that is not checked;
- `bound T v...`: TLC does not explore the states where an Integer or String attribute leaves these values;
- `symmetry`.

`tlaops default` takes 2 objects per concrete class, Integer 0..2, String 'a' and 'b', the existing objects or undefined, one `new C` step per class and one `call C::op` step per operation that is not a query, bounds equal to the domains, and invariants everywhere.

Check: `ops-probe/settings/civstat.settings` describes the environment of `Civstat.tla` (AtomicBirth). TLC checks the meaning in both directions, with a hand-written state mapping (`ops-probe/match/`): the generated spec refines the hand-written spec, and the reverse, with 11 161 states on each side. A negative witness (one field of the mapping made wrong) is detected at the first step. Only one difference is intended: in the grouped step, `@pre` reads the state after `new`, as USE does. The hand-written spec read the state from before. This changes nothing for civstat.

Order of work: this check needs the generated actions, so the B3 code was written before B2 was checked. No check was skipped.

### B3. SOIL bodies become actions

Rules (`Ops.java`, command `tlaops`):

- The state is a single record `st`, in the shape that the invariant translator reads. `last` keeps the step, its arguments and the state from before the call (`pre`), which `@pre` reads.
- A body is a function from one configuration (the state and the SOIL variables) to the next, or `Fail` when USE would roll back the call: an undefined object to assign or to link, a link already present or absent, a precondition that is not true, a `result` never assigned. Whatever a statement does not affect keeps its value.
- An `if` whose condition is undefined takes the `else` branch, as SOIL does. `declare` resets the variable to undefined. A `new` in a body takes a free object from the pool and applies the `init:` clauses in model order.
- A postcondition is an invariant over (`last.pre`, `st`). A postcondition that cannot be translated makes the operation refused, because USE would roll back the call if the postcondition were false.
- The call follows the class of the object (redefinitions), as `MObjectOperationCallStatement` does.

Checks on civstat (`ops-probe/check-generated.sh`, results in `ops-probe/civstat-generated.tsv`):

| Run | TLC result | USE on the replayed path |
| --- | --- | --- |
| invariants everywhere, `new` and `birth()` separate | `attributesDefined` violated at step 2 | `attributesDefined` FAILED |
| `new` + `birth()` in one step | `nameIsUnique` violated: two `birth('Ada', #female)` | `nameIsUnique` FAILED |
| broken `marry()` (the spouse is no longer married) | `maleHasMarriedWife` violated at step 4, `O_Person2.marry(O_Person1)` | the same postcondition does not hold |
| 3 persons, without `nameIsUnique` | no error, 11 161 states | |
| 4 persons | no error, 524 545 states | |
| 5 persons, symmetry | no error, 215 729 states | |

The three state counts are those of the hand-written spec. Time, under equal conditions (1 worker, same machine): 69 s against 18 s for 4 persons, 111 s against 29 s for 5 with symmetry. Both specs generate the same number of states (1 918 625 and 1 009 289). Without invariants, it is 58 s against 18 s: the gap comes mostly from computing successors. Inference, without profiling: the copy of the configuration at each statement and the translator's `Undef` guards. The 9 s and 10 s of section 2 were measured under other conditions, probably with several workers (inference).

Corpus (`translator/scripts/ops-corpus.sh`, `results/ops-corpus.tsv`, `results/ops-refusals.tsv`), default settings: 20 models contain `begin`. 3 do not load in USE (negative parser tests). The other 17 have 47 operations that are not queries. 19 are translated, in 11 models, 7 of them fully. Refusals:

| Construct | Operations | Models |
| --- | --- | --- |
| class with a state machine | 17 | 4 |
| call of an operation with a SOIL body inside a body | 4 | 3 |
| `for` over an unordered collection (USE iterates in hash order) | 4 | 1 |
| operation without a body (pre/post only) | 2 | 1 |
| `Real` | 1 | 1 |

Each TLC run takes 1 to 2 s, mostly startup. The largest bounded state space has 15 681 states (projectworld, 4 s). TLC reports 4 violations: `attributesDefined` (civstat) and a multiplicity of `Employs` (projectworld), both right after a `new`, and two postconditions that are false by the design of the tests (t084 `notOne`, t121 `inc2`). USE confirms all four on the replayed path. The default domains do not satisfy some preconditions: `accept(i)` of CoffeeDispenser requires a coin from 10 to 200, and the marriages of t094 and t095 require a gender that nothing assigns.

Disagreements: none between the generated spec and the hand-written spec, and none between TLC and USE on the replayed paths.

Risks:

- An evaluation error in an action (a navigation that finds several objects where the multiplicity allows one) stops TLC with an `Assert`, whereas USE would roll back the call. The error is loud, not silent.
- `skip` on a postcondition keeps steps that USE would roll back if the postcondition were false.
- The `CHOOSE` of a `new` in a body is safe under symmetry by an argument, not by a proof. An exhausted pool disables the step: it is a bound, like those of the ModelValidator.
- The generated spec is about 4 times slower than the hand-written spec.

What B4 will need:

- Replaying a trace: `scripts/trace2soil.py` reads the TLC JSON trace (`-dumpTrace json`), but it guesses the types. A string "Undef" or "E::x" would be misread. The parameter types must be supplied, for example in `ops.tsv`.
- In the shell, a false postcondition pauses USE ("Evaluation is paused") and USE waits for `c`. Standard input must be closed and the trace replayed step by step.
- Comparing the USE state and the TLC state at each step, with the name mapping: `!create O_Person1 : Person` keeps the name, but a `new` in a body gives `C1` in USE and the first free object in TLC.
- For USE scenarios as allowed executions: the scripts use `!create`, `!set` and `!insert` outside any operation. This needs either environment steps for these commands, or an initial state taken from USE (the state encoder of `tla` can do this). It also needs pools and domains derived from the scenario.

## 8. B series: units B4 and B5 (2026-11-26)

The run outputs stay outside the repository. The summary TSV files are in `translator/results/ops-*.tsv`. Each number below is measured on one run, unless stated otherwise.

### Tools added

- **`infotla <fichier> <étiquette> [expr ;; expr ...]`**, a plugin command. It writes the current USE state in the shape of the `tlaops` state (`objs`, `cls`, `att`, `lnk`), with the value encoder of `tla`, the one that the invariant oracle validated, and the value of each OCL expression. Its name starts with `info`, so USE also runs it during the pause that follows a false postcondition (`Shell.ppcShell`). The state is then the one that the call left.
- **`types.tsv`**, written by `tlaops`: the pools, the classes and their parents, the enumerations, the type of each state attribute, of the parameters and of the results, each declared operation (body, query or nothing), and the precondition that each `PreC_` operator checks. The trace tools no longer guess any type.
- **The `contract C::op` setting** translates the `Pre_` guard and the postconditions of an operation, with or without a body, for an `openter` ... `opexit` step. No `Next` step executes it: TLC cannot enumerate the states that a postcondition allows. Each precondition has its own `PreC_` operator, and `Pre_` is their conjunction.
- **`scripts/tlaval.py`** reads TLA+ values, in the TLC output as well as in the `infotla` output. A string and a model value are no longer confused. A tuple, a record and a function that are equal in TLA+ give the same value.
- **`scripts/replay.py`** replaces `trace2soil.py`, which I deleted. `check-generated.sh` uses it. Its three replays now compare the states step by step.
- **`scripts/scenario.py`** and **`scripts/witness.py`**, and the drivers `ops-replays.sh`, `ops-scenarios.sh`, `ops-witnesses.sh`, then `ops-oracle.sh`, which runs the whole behavior oracle.

`TlaCommand.value` became static so that `infotla` can use it. The 17 corpus specs are byte-for-byte identical before and after the planted bugs were added, when none is enabled.

### B4. From TLC to USE: replay each behavior

`replay.py` writes the USE commands of a TLC trace, step by step. Each argument is written according to the type of its parameter (`types.tsv`). After each step, `infotla` reads the USE state and `check` judges it. An object that a body creates gets a SOIL variable named after its pool object, and the USE state is read with this mapping. At the last step, for lack of a variable, the mapping is the bijection, class by class, that makes the states equal. A trace that ends on a false postcondition ends with `c`, because USE is paused at that point.

The comparison checks at each step: USE accepts the step; its state equals the TLC state (live objects, classes, attributes and associations of the spec state); the result of a call equals the TLC result; the invariants and multiplicities that TLC checked hold in USE. At the last step, the check that TLC finds violated is also violated in USE.

The replayed traces are each counterexample, and for each translated operation a coverage trace: the shortest behavior that ends with a call of the operation whose postconditions hold. TLC explores only the states where the postconditions held, because USE rolls back the call otherwise.

| Traces | Replayed | Agreeing | States compared, equal | Not reached |
| --- | --- | --- | --- | --- |
| civstat (`check-generated.sh`), 3 counterexamples | 3 | 3 | 13, 13 | |
| corpus, 4 counterexamples and 13 coverage traces | 17 | 17 | 63, 63 | 6 |
| B5 probes, 2 counterexamples and 15 coverage traces | 17 | 17 | 66, 66 | 2 |

The operations that are not reached are unreachable by construction or by the default domains. `C::i` (t084), `C::inc2` (t121), `failEnter` and `failExit` (probe) have a precondition or a postcondition that is always false. `marry` of t094 and t095 requires a gender that nothing assigns. `A::op1` (t22b) and `Company::start` (projectworld) are not reached with the default domains.

Negative control: the trace of the broken `marry()`, replayed on the correct model, gives a different state at step 3 and a postcondition that holds in USE. The comparison reports it.

### B4. From USE to TLC: each scenario is a behavior of the spec

`scenario.py` runs the scenario in USE as written, with an `infotla` after each command, and before each call for the receiver and the arguments. The settings come from this run: one pool per class as large as the largest number of objects alive at once, one `new` step per class created, one `call` step per operation called, and one `contract` per operation entered. TLC then follows the USE states with the actions of the spec:

- `new`: `!create`, `!x := new C` or `!new C` outside an operation, through `Step_new_C`;
- `call`: `!x.op(...)` or `!v := x.op(...)` outside an operation, for an operation with a body, through `Step_call_C_op`. `C` is the class that declares the operation, so the step goes through the choice of the redefinition according to the class of the object. The result of the spec must equal the value that USE gives to `v`. A call that USE refuses (a precondition, a statement that fails) must be a call for which `Call_` is `Fail`, and the state must stay the same. The rollback after `c` is a step back to the previous state;
- `enter`: `!openter` changes nothing. The `Pre_` guard must be true if USE enters, and false if USE refuses;
- `exit`: `!opexit [r]` checks the contract, the guard in the state of the `openter` and the postconditions between that state and the state of the `opexit`;
- `env`: any other command (`!set`, `!insert`, `!delete`, `!destroy`, the commands between `openter` and `opexit`). The next state is the USE state, like an initial state taken from USE.

At each state, TLC writes the value of each check of the spec (invariants, multiplicities, postconditions), and before each call the value of each precondition. The comparison matches them against the USE verdicts: `check`, the lines `precondition ... is true|false` and `postcondition ...`, and the `[Error]` blocks of a SOIL call. The object that a `new` takes in a body is predicted: TLC orders the model values in the order in which the cfg declares them (measured on a test module), so `CHOOSE` takes the free object with the smallest index.

Scenario count, measured: 18 example scripts call an operation (16 through `openter`, 2 through a SOIL call), as the plan said. 9 shell tests expect a precondition or postcondition verdict. The plan counted 10: t093 contains only the model summary line "0 pre-/postconditions".

| Scenarios | Count | Allowed, verdicts agree | Steps new, call, contract, env, unchecked | Verdicts compared, agreeing |
| --- | --- | --- | --- | --- |
| example scripts | 18 | 18 | 55, 3, 61, 193, 31 | 2000, 2000 |
| shell tests | 9 | 8, and 1 TLC error | 28, 8, 36, 89, 7 | 1046, 1046 |
| B5 probes | 3 | 3 | 12, 22, 1, 8, 4 | 76, 76 |

The TLC error is t095. After `cyd.marry(ada)`, `ada` has two husbands, and the navigation in the postcondition hits this multiplicity violation. USE judges the postcondition false, and the translator stops on an `Assert`. This is the risk noted in B3. The 23 verdicts before this state agree.

The unchecked steps are refused by name: `Real` (Employee, EmployeeExtended, Polygon), `oclIsNew` in a postcondition (Graph, t107), `Tuple` (t042), a query with pre/post called in a postcondition (NestedOperationCalls), a `for` over a set (projects2), and a call of a SOIL operation inside a body (t084).

Not all the scripts run as is. `abcd_*.cmd` read `c:/use/civstat/...`: the file is looked up next to the script. tollcoll01 reads `Point_southConnect.cmd`, but the file is named `Point_southconnect.cmd`. `EmployeeExtendedRaiseSalary.cmd` runs after the numbered files of its folder. `dotests.cmd` opens a `.testsuite` and is not a scenario.

Negative control, on each run: `prepare.soil` with `Ada` named `Adb` in the state after her birth. TLC stops at step 3.

### B4. The reached states serve as witnesses for the ModelValidator

`witness.py` makes TLC explore each spec, only through the states where every check holds. It keeps one state per distinct set of witness bounds (`ci/oracle/witness.sh` depends only on the sizes and the literals), at most 5 per spec, largest first. USE builds the state and judges it. If USE accepts it, the validator must find a solution with the bounds of `witness.sh`.

14 specs, 49 states: 36 solutions found and accepted by the USE `check`, no UNSAT. 10 states are skipped because they have no objects (the initial state). 3 are validator errors on civstat, which refuses the invariant `nameCapitalThenSmallLetters` ("OCL operation substring is not supported"). The witnesses are small: 4 objects at most.

### Budget

The full oracle (`ops-oracle.sh`) takes 142 s on 4 cores, one run: civstat 18 s, corpus 18 s, replays 12 s, probes 22 s, scenarios 32 s, witnesses 40 s (`results/ops-oracle.tsv`). The budget was in the range of 11 minutes. One round over the 16 planted bugs took 42 minutes.

### B5. Planted bugs in the translation of actions

`Ops.java` contains 16 planted bugs, enabled by the variable `TLA_OPS_MUTANT`. Each one counts the places where it changes the translation, to tell a bug that no model exercises from a bug that the checks miss. All are exercised, from 2 to 234 times per round. `ops-mutants.sh` reruns the whole oracle for each bug, and `mutant-row.py` says which checks detect it: a row changes from one accepted result to another, or from one failure to another. A row that disappears (an operation that is no longer translated) does not count, because no oracle judges it.

Three measurements, in this order: the existing checks alone, with no probe written (`results/ops-mutants-before-probes.tsv`); with the probes derived from `StatementEffectTest` (`ops-mutants-derived-probes.tsv`); with the gap-closing probes and the oracle fixes (`ops-mutants.tsv`).

| Planted bug | Applied (before, final) | Before the probes | Derived probes | Final | Detected at the end by |
| --- | --- | --- | --- | --- | --- |
| `frame-att`: an attribute assignment loses the value of the other objects (forgotten frame) | 91, 109 | yes | yes | yes | civstat, replays, scenarios |
| `frame-link`: a link insertion loses the other links (forgotten frame) | 34, 43 | yes | yes | yes | scenarios |
| `frame-objs`: `new` forgets the existing objects (forgotten frame) | 121, 136 | yes | yes | yes | civstat, replays, scenarios, probes |
| `guard`: the preconditions are ignored (ignored guard) | 91, 94 | yes | yes | yes | civstat, replays, scenarios, probes |
| `atpre`: `@pre` reads the state after the call | 231, 234 | yes | yes | yes | civstat, replays, scenarios |
| `atpre-new`: in `new C call op`, `@pre` reads the state from before `new` | 3, 3 | yes | yes | yes | civstat |
| `init`: `new` does not apply the `init` clauses | 3, 3 | yes | yes | yes | replays, scenarios |
| `dispatch`: a call executes the operation of the step's class, not the redefinition | 2, 4 | no | no | yes | scenarios |
| `result`: a result never assigned is not a failure | 14, 29 | yes | yes | yes | replays |
| `nofail`: a failing statement is skipped, and the body continues | 100, 124 | no | no | yes | scenarios, probes |
| `stale-read`: the statements of a body read the entry state | 155, 197 | no | no | yes | scenarios, probes |
| `ifundef`: an `if` with an undefined condition takes the `then` branch | 38, 44 | no | no | yes | scenarios, probes |
| `undef-target`: assigning an attribute of an undefined object is not a failure | 91, 109 | no | no | yes | scenarios, probes |
| `dup-link`: inserting an existing link, or removing an absent link, is not a failure | 64, 79 | no | yes | yes | scenarios, probes |
| `new-fresh`: `new` in a body can take a live object | 9, 15 | yes | yes | yes | replays, scenarios, probes |
| `mult`: a multiplicity upper bound that is 1 too high | 75, 87 | no | no | yes | scenarios |

- **Before any probe: 9 of 16.** The existing checks detect the three forgotten frames, the ignored guard, the two `@pre` read in the wrong state, the forgotten `init` clauses, the result never assigned and the `new` that reuses a live object. The ModelValidator witnesses detect no bug, in any measurement.
- **With the derived probes: 10 of 16.** The only new detection is `dup-link`, by the coverage trace of `unlink`.
- **With the gap-closing probes and the oracle fixes: 16 of 16.**

The gaps and how they were closed:

- `dispatch` was a gap in the oracle. A scenario step named the class of the object, so it never went through the choice of the redefinition. It now names the class that declares the operation. The shell test t105, which calls `f()` through a variable of the superclass, serves as the probe (`action-probes/scenarios.txt`). t105 has no pre/post verdict, so it is outside the contract tests.
- `ifundef` was also a gap in the oracle. The derived probe `condUndef` (case "condition = oclUndefined(Boolean)") puts the branch into the result, and the result was compared only through the postconditions. The replays and the scenarios now compare the result of each call. No probe was added for it.
- `stale-read`, `undef-target`, `nofail` and `mult`: no case of `StatementEffectTest` reads in a body what it has just written, assigns to an undefined object, follows a failing statement with another statement, or violates a multiplicity. `action-probes/holes.use` and `holes.cmd` vary the closest cases. They were written after the gap was found, and say so in a comment: they prove that the probe covers the bug, nothing more.
- `guard`: during B4, a refused `openter` checked only the preconditions one by one, not the `Pre_` guard. Fixed before the first measurement, which therefore counts the guard.

The derived probes (`action-probes/statements.use`, `statements.cmd`) follow the cases of `StatementEffectTest` in order, on the `TestSystem` model without its association class: each statement of the case becomes the body of an operation, and the script calls it. The test has 11 methods and 32 cases excluding undo and redo (counted on the case headers). The plan counted 23, a figure that I cannot reproduce. 15 cases have a behavior probe. Link objects (6 cases) are outside the probe model, because `tlaops` refuses association classes. The named `new` (2 cases), `destroy` (4), the `for` of the first iteration case and the operation call inside a body (1) are refused by name, and the probe scenario shows each refusal. The three remaining cases are about the scope of shell variables ("vanish", "shadows"): in a body, USE refuses an undeclared variable. The contract shell tests are already the 9 scenarios of B4.

### USE bug found along the way

Reproduced with USE 7.5.0 alone, not reported. In the shell, `!opexit` without the result value that the operation requires still exits the operation: `info opstack` then says "no active operations", and `!opexit 'x'` says "No current operation". `StatementEffectTest.testOpEnterOpExit` expects the opposite: the operation stays on the stack. In the sources, `MSystem.exitNonQueryOperation` pops the stack in a `finally`, even when the result check fails. The API rolls back the failed statement, which puts the operation back on the stack, but the shell runs `openter` and `opexit` without rollback (`Shell.cmdExec`, `undoOnFailure = false`). The probe therefore enters the operation again before `!opexit 'asdf'`.

### Final checks

- `translator/all.sh`, rerun at the end (27 min on 4 cores): 0 disagreements, 357 distinct invariants in 37 models, 11 of 11 planted bugs detected. The invariant TSV files are identical to those in the repository, timings excluded, except three rows of `mc.tsv`, column `S0_symmetry_result`: Tree, actionsemantics and t101. With the jar built from commit 4fb76f9, the specs of these three cases are byte-for-byte identical to those of the run (measured). These three rows in the repository are therefore stale. Commit 4fb76f9 added the column and the bound of 2 to 6 objects together, and these rows come from a run without the bound (inferred: the class of Tree has 9 objects, stopped at 300 s; t101 has 5 967 objects, `Permutations` fails). With the bound: Tree has no symmetry spec, actionsemantics gives the same violation as without symmetry, and t101 gives no violation, over two runs. The three cells of `mc.tsv` (symmetry result and time) were replaced by those of the final run. The rest of the file is unchanged.
- The behavior probes were first in `translator/probes/ops/`. `run.sh` takes every `.use` file under `probes/` as an invariant probe, and `models.tsv` had two extra rows. They are now in `translator/action-probes/`. `run.sh` rerun alone gives an identical `models.tsv` (214 rows).
- `ops-probe/check-generated.sh` with `FULL=1`: the 9 runs give the same verdicts, state counts and depths as before. The replay column now gives the compared states (`ops-probe/civstat-generated.tsv`).
- The behavior oracle, rerun after the probes were moved: the 9 `ops-*` TSV files are identical, timings excluded (163 s for this run).

### Risks

- The environment steps of the scenarios are not checked: their state is the USE state. Because the spec translates neither `!set` nor `!insert`, nothing is lost, but nothing is proven about these commands.
- The object that a `new` takes in a body is predicted by the TLC order of model values. If this order changed, the scenarios would fail loudly, without false agreement.
- Two objects of the same class created by the same body: the mapping is the bijection that makes the states equal. No model does this (inference, from the replays).
- The result of an operation without a body (`!opexit r`) is compared only through the postconditions.
- The witnesses are small (4 objects at most) and detect no translation bug: they test the validator, and the spec very little.
- A bug that changes only the number of states, without a violation, is seen by no oracle: `corpus_changed` records it without judging it.
