# Phase E, unit E1: fairness and temporal properties in the USE model

Notion 10 of `gaps.md`, fairness, and notion 11, temporal properties, are now written in the USE model. Each one is a `@tla` annotation on an operation. `tlaops` turns `fair` into a `WF_vars` or `SF_vars` conjunct of `Spec`, and each temporal property into one `PROPERTY` of the cfg. The grammar does not change. USE parses the annotations and ignores them, so its `check` gives the same answers. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred.

`analysis/phase-e/run-e1.sh <out dir>` reruns every number below from scratch. It takes the same `USE_FORK`, `USE_RELEASE` and `TLA2TOOLS` as `run-d2.sh`, and it exits 1 when a verdict is missing. The probe is `analysis/phase-e/counter.use` under `counter.settings`. The judge is the hand-written `analysis/phase-e/Counter.tla`.

## The notation puts the operator in a value

```
@tla(fair="weak")              -- or "strong", on an operation that a step of the settings calls
inc()
begin self.n := self.n + 1 end
pre below: self.n < 2

@tla(property="eventually")    -- or "always", or "infinitelyOften"
isTwo() : Boolean = self.n = 2

@tla(leadsTo="isTwo")
isZero() : Boolean = self.n = 0
```

The lead's notation had keys without values, such as `@tla(always)`. USE's grammar requires `key="value"` in an annotation (read: `grammars/base/USEBase.gpart:488-492`). The temporal operator is therefore the value of a `property` key. `leadsTo` keeps the form that the lead gave.

| Annotation | Generated TLA+ |
|---|---|
| `fair="weak"` on `C::op` | `Spec == Init /\ [][Next]_vars /\ WF_vars(D)`, where `D` is the disjunct of `Next` for a step that calls `op`, `\E self, args : Step(self, args)` |
| `fair="strong"` | The same with `SF_vars` |
| `property="always"` on `C::q` | `\A o \in ObjsOf(C) : [](o \in st.objs => q(st, o) = TRUE)` |
| `property="eventually"` | `\A o \in ObjsOf(C) : [](o \in st.objs => <>(o \in st.objs /\ q(st, o) = TRUE))` |
| `property="infinitelyOften"` | `\A o \in ObjsOf(C) : [](o \in st.objs => []<>(o \in st.objs /\ q(st, o) = TRUE))` |
| `leadsTo="p"` on `C::q` | `\A o \in ObjsOf(C) : (o \in st.objs /\ q(st, o) = TRUE) ~> (o \in st.objs /\ p(st, o) = TRUE)` |

`ObjsOf(C)` is `{x \in AllObjs : ClassOf[x] \in S}`, with `S` the names of `C` and its subclasses. With fairness, the cfg says `SPECIFICATION Spec`. The pair `INIT Init` and `NEXT Next` would make TLC drop the fairness conjuncts. A model without `fair` keeps `INIT` and `NEXT`, so its cfg does not change.

`tlaops` refuses each of these annotations with a message, in a `property` or `fairness` row of `ops.tsv`, and leaves it out of the spec:

- an unknown key;
- a `fair` value other than `weak` or `strong`;
- `fair` on an operation that no translated step calls;
- an unknown `property` value;
- a query that has parameters, is not Boolean, has no OCL body, or is overridden in a subclass;
- a `leadsTo` target that does not exist;
- any property when the settings use `symmetry` or `bound`.

## TLC gives the same verdicts on both specs

All numbers in this table are measured by `run-e1.sh`.

| Check | Generated `UseOps.tla` | Hand-written `Counter.tla` |
|---|---|---|
| 1. `eventually isTwo`, no fairness | Violated. The 4-state trace ends in stuttering at `n = 1` | Violated, with a stuttering trace |
| 2. `eventually isTwo`, `fair="weak"` | No error, 4 distinct states | No error, 4 distinct states |
| 3. `isZero leadsTo isTwo`, no fairness | Violated | Violated |
| 3. `isZero leadsTo isTwo`, `fair="weak"` | No error | No error |
| `always inRange`, `fair="weak"` | No error | Not written |
| 4. Control, `eventually isThree`, `fair="weak"` | Violated, with a 5-state lasso | Violated |
| Refusals in `refused.use` | 7 annotations give 7 refused rows. No `PROPERTY`, `WF_` or `SF_` reaches the output | Not applicable |

The 4 distinct states are the same in both specs (inferred from the traces). The counter does not exist yet, and then `n` is 0, 1 and 2. The generated spec also holds `last`. Each state has one predecessor, so `last` adds no state.

Check 5 runs the fork's USE on `counter.use`. The commands create a counter, run `check`, call `inc` twice, evaluate `isTwo` and `isZero`, and run `check` again. Both checks print 0 failures and no error. The transcript is byte-identical to the one for the same model without its annotations, with times masked (measured).

Check 6 runs `run-d4b.sh`, which runs `run-d4a.sh`, `run-d3.sh` and `run-d2.sh`. It exits 0. Its output equals a run at 472836e line for line, with timestamps masked (measured, outside the script). In the script, the translator built from 472836e and the new one write byte-identical `UseOps.tla`, `UseOps.cfg` and `UseOpsAtomic.tla` for 12 pairs of model and settings without the new annotations. That is 26 files, and 0 differ (measured).

## Soundness limits

- **Objects that appear during the run.** The quantifier ranges over the pool, which is a constant superset of the objects that a run can create, so TLC can check it. An object is judged from its creation on. `always` holds while the object exists, and `eventually` and `leadsTo` count only states where it exists. An object that is never created satisfies every property vacuously. The reading is sound because no step destroys an object. `tlaops` refuses `destroy` in a body (read: `Ops.java`, `MObjectDestructionStatement`), so an object that exists keeps existing. If destruction is added, either pool names are never reused or the properties need a new reading.
- **Fairness granularity.** `WF_vars` applies to the whole step, which is the disjunction over every object and argument. It does not promise that each object gets its turn. The formula `\A self : WF_vars(Step(self))` would promise that. With one object the two agree (inferred). A probe with two objects would tell them apart.
- **Refinement.** The atomic spec of `refines atomic` has no fairness, so `Refines` checks safety only.
- **Symmetry and bound.** TLC's liveness checking is not sound under symmetry reduction or a state constraint, so `tlaops` refuses properties in both cases.
- **USE's checker.** USE judges no temporal property and no fairness. TLC is the only judge (inferred, as `gaps.md` says).

## Unit E2: the environment, bounds and constants in the USE model

Before E2, the environment of `tlaops` lived in a settings file that USE does not read: pools, argument domains, steps, labelled calls, contracts, invariant timing, skips, bounds, symmetry and `refines atomic`. Each directive of that file is now also one key of a `@tla(...)` annotation in the model. `tlaops model <out dir>` translates a model with no settings file. `Settings.annotations()` turns the keys into the same directive lines that the file parser reads, so both forms have one parser and one meaning.

### Each directive goes on the element it is about

USE keeps one annotation per name on an element (`Annotatable` keeps a map keyed by name), so several keys share one `@tla(...)`. A value is the rest of the directive line as the settings file writes it. USE accepts `@tla` on the model, an enumeration, a class, an attribute, an operation, an invariant, a precondition or postcondition, an association and an association end (read: `USEBase.gpart`, rules `model` to `prePostClause`).

| Settings directive | Annotation | Element |
|---|---|---|
| `objects C n` | `objects="n"` | class `C` |
| `domain C objects undefined` | `domain="objects undefined"` | class `C` |
| `domain E #a #b` | `domain="#a #b"` | enumeration `E` |
| `domain T v...`, `T` a built-in type | `domain_T="v..."` | model |
| `param C::op p v...` | `param_p="v..."` | operation `op` |
| `step new C` | `step="new"` | class `C` |
| `step call C::op` | `step="call"` | operation `op` |
| `step new C call op` | `step="new call"` | operation `op` of `C` |
| `calls C::op n [reuse]` | `calls="n"` or `calls="n reuse"` | operation `op` |
| `contract C::op` | `contract="true"` | operation `op` |
| `invariants every-state`, `after-calls` or `after C::op...` | `invariants="..."` | model |
| `skip C::inv` | `skip="true"` | invariant `inv` |
| `skip C::op::post` | `skip="true"` | postcondition `post` |
| `skip Assoc::end` | `skip="true"` | association end `end` |
| `bound T v...` | `bound_T="v..."` | model |
| `symmetry` | `symmetry="true"` | every class that has a pool |
| `refines atomic` | `refines="atomic"` | model |

Three directives go on the model, and each has a reason:

- **Domains and bounds of a built-in type.** `Integer`, `String`, `Real` and `Boolean` have no element in the model, so the key names the type. A `domain_T` or `bound_T` key that names a class or an enumeration is refused, because that type has its own element.
- **Bounds are per type, not per attribute.** `bound T` constrains every attribute of type `T` (read: `Ops.bound()`). A key on one attribute would read as a bound on that attribute alone. `tlaops` therefore refuses any `@tla` key on an attribute and names the model form in its message.
- **Invariant timing and `refines atomic`.** Both apply to the whole spec.

`symmetry` in the settings file covers every pool at once. On a class it says that the class's pool is symmetric. The translator has one switch for all pools, so it refuses the annotation unless every class that has a pool carries it.

Steps keep the order of the file. Classes come by name, the class's own `step="new"` first, then its operations in declaration order (`getPositionInModel`). That order gives the same `Next` disjuncts as each probe's settings file.

### The file and the annotations together

`tlaops <settings file> <out dir>` merges the file with the model's annotations (`Settings.merge`). A directive that both give must say the same. Any difference is refused with a message that names the directive and both values, and no spec is written. Directives that only one side gives are kept. The file's steps come first. A model with no environment annotations gives the file's settings unchanged, so its output is byte-identical to before. `tlaops default` ignores the annotations, as before.

An unknown key on an element that the reader owns (model, enumeration, class, attribute, precondition, postcondition, invariant, association, association end) is refused. An operation's keys `fair`, `property` and `leadsTo` stay with E1's reader in `Ops`, which skips the environment keys.

### Results

All numbers are measured by `run-e2.sh`.

| Check | Result |
|---|---|
| 1. Each annotated model alone, against its original model with its settings file | 13 pairs, 28 files byte-identical (`UseOps.tla`, `UseOps.cfg`, and `UseOpsAtomic.tla` for 2 pairs), 0 differ |
| 2. The file and the annotations together | Agreeing file and annotations give the settings version. 3 conflicts (`objects`, `calls`, `invariants`) are refused with a message, and no spec is written |
| 3. The fork's USE on each annotated model and on the same model with its `@tla` lines removed | 10 models, `check` transcripts identical, with times masked |
| 4. `run-e1.sh` | Exit 0, with the numbers of E1 unchanged: 26 files byte-identical to 472836e, 7 refused rows, 4 distinct states on both specs |

The 13 pairs are `birth-labelled`, `refines` on `birth-labelled` and on `birth-fixed`, `bump`, `bump-once`, `bump-reuse`, `incby`, `transfer`, `copy`, `refuse-if`, `counter`, and two on `civstat.use` of USE 7.5.0. The annotated copies are in `phase-e/e2/`, written by `e2/annotate.py`. `run-e2.sh` annotates `civstat.use` from the USE release with the same script. `civstat` replaces `ops-probe/settings/civstat.settings`. `civstat-sym` replaces `e2/civstat-sym.settings`, which uses every directive form of the table: 5 persons under symmetry, a bound, an enumeration domain, a parameter domain, a contract, `invariants after`, and skips of an invariant, a postcondition and a multiplicity.

### Limits

- `step new C call op` on an annotation takes `C` as the class that declares `op`. A settings line that creates a subclass and calls an inherited operation has no annotation form yet.
- An operation takes one `step` value, so one operation cannot carry both `step="call"` and `step="new call"`. No probe does this.
- `tlaops` reads the annotations of the model it loads. The segment model that `Split` writes keeps the class annotations and drops those of a labelled operation, but `tlaops` reads only the original model, before the split.

## Unit E3: no silent run, and the initial state in the USE model

### Part 1: tlaops wrote no spec and printed only a file name

When USE starts in one folder and loads `incby.use` by a path from another folder, `tlaops <settings> <out dir>` printed `tlaops: incby.use` and wrote no spec. The root cause is in `TlaOpsCommand.performCommand`, which read the model source with `Files.readString(Paths.get(model.filename()))`. For a model on USE's command line, `MainSwing` compiles the model under its bare file name, so the read resolved against the JVM's working folder and threw `NoSuchFileException`. The message of a `java.nio` exception is only the path, and the `catch` printed that message alone.

The run with a one-line settings file from the model's own folder writes the spec. The symptom needs the other folder, not the minimal file.

- `TlaOpsCommand.source()` reads the bare name when it exists. Otherwise it reads `Options.specFilename` when that path has the same file name. When neither path exists, `tlaops` refuses with a message that names the file and the folder.
- `TlaCommand.io()` gives the message of every I/O failure of `tla`, `infotla` and `tlaops`. A missing file reads `no such file <path>`.
- `no-silence.sh` replays five runs. Three must write a spec: from the model's folder, from another folder and with an absolute model path. Two must refuse with a message: a missing settings file, and the model given as the settings file. The translator at 151cc6c fails the second run.

### Part 2: the notation

`@tla(init="C::op")` on the model, or `init C::op` in a settings file, names an operation with a SOIL body and no parameters. The initial state is the state after `new C` on the empty state and then `C::op` on that object. Both forms merge like the other directives, and a file and a model that name different operations are refused.

```
@tla(init="World::setup", invariants="every-state")
model InitProbe
```

`Ops.initState()` derives `Init` by the same statement translation as a step's body. The spec keeps `Init == st = InitState`, and `InitState` becomes:

```
EmptyState == [objs |-> {}, cls |-> ClassOf, att |-> ..., lnk |-> ...]
InitObj == CHOOSE x \in Pool_World : TRUE
InitRun == Run_World_setup(New_World(EmptyState, InitObj), InitObj)
ASSUME InitRun # Fail
InitState == InitRun.s
```

The translator derives the state as TLA+ and does not run the body in USE. A run in USE would give one state, but it would be a second evaluator beside the one that the actions use, and the two could disagree. Translated, the body is judged by TLC the way every step is. `new` in a body picks its object with `CHOOSE`, and `InitObj` is a fixed member of the pool, so `Init` has one state. The objects of the initial state hold pool members, so the pools still bound what `new` steps can add. A body that fails, by a false precondition or a statement that USE refuses, makes the `ASSUME` false, and TLC stops with an error. What the translator cannot translate is refused with a message, and no spec is written. A model without `init` keeps the name `InitState` for the empty state, so its output is unchanged.

### Results

All numbers are measured by `run-e3.sh`.

| Check | Result |
|---|---|
| 1. `e3/init.use`: `World::setup` creates a person and an account, sets their attributes and links them | TLC computes 1 initial state. `InitCheck` finds it equal to USE's state: 0 false assumptions. The control with a changed balance makes 1 assumption false. 2 distinct states in all, since one `step new Account` can add the second account of the pool |
| 2. The same body with a negative balance, under `inv notNegative` | USE's `check` reports `notNegative` FAILED. TLC reports `Inv_Account_notNegative is violated by the initial state`, with a trace of 1 state |
| 3. An init that the translator cannot handle | 4 of 4 refused with a message, and no spec: `new` with an object name, an init operation with a parameter, a class without a pool, and an operation that does not exist |
| Settings form | `init World::setup` in a file, on the model without the key, gives a byte-identical `UseOps.tla` and `UseOps.cfg`. A file that names `World::build` is refused: `disagree on init` |
| USE's answers | The fork's `check` and `info state` after `World::setup` print the same 25 lines on `init.use` and on the model with its `@tla` lines removed, with times masked |
| 4. Models without `init` | 56 files byte-identical between the translator at 151cc6c and this one, 0 differ: the 13 E2 pairs, in the annotation form and the settings form. `run-e2.sh` exits 0 with 28 files byte-identical and 3 of 3 conflicts refused. `split-check.sh` with 30 seeds exits 0: 6 seeds agree, 24 differ for a listed reason, 0 unexplained |

Check 1 compares the states in TLC. `run-e3.sh` turns USE's state after `!create w : World` and `!w.setup()`, as `infotla` prints it, into a TLA+ value. The module `InitCheck` extends the spec and asserts that the value equals `InitState`: objects, classes, attributes and links. USE names objects differently, so each USE object maps to the one object of its class in `InitState`. The script asserts that each class has one object on both sides. A control module with the balance changed to 8 makes an assumption false, so the comparison can fail.

### Limits

- The object that runs the init operation stays in the state and takes a member of its class's pool. In the probe, that is one `World`.
- USE itself has no initial state. In USE, the same state needs `!create w : World` and `!w.setup()`, as `run-e3.sh` runs them. The annotation does not change what USE prints.
- The check 1 comparison maps objects by class, so it needs one object per class. A probe with two objects of one class would need a search over bijections.
- No probe puts `init` on a labelled operation, or uses `init` together with `refines atomic`.
