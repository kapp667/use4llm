# Spec of U16: a slice instead of a whole-model refusal

Goal: the TLA+ plugin is never wrong in silence. A model with a construct that the plugin cannot translate gets a verdict on the part that it translates. Every element of the model has one status in the verdict file. A run that checked less than the model exits 0 only when `-expect` names everything it left out. A deadlock or a property verdict on a slice that lost a step is refused. An empty slice is refused with its reason.

Scope: build commits 3 to 6 of the U16 section of `p2p/tla-plugin/plan.md`. The design is `p2p/tla-plugin/shape.md`, sections "Slice and element status", "Slicer", "Outcomes and the verdict file", and the contracts of `TlaCommand`, `Reporter`, `SpecWriter`, `TlcRunner`, `Emitter` and `CheckPlanner`. The shape changes that the code needs are listed in section 3.4.

Files of this spec are in the folder `spec-16-files/` next to it. `<TLC_JAR>` is the pinned `tla2tools.jar`. Every run below uses `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr [-q] <model> script.cmd`, with `script.cmd` holding one `tla ...` line and `exit`. A transcript is from the run without `-q`. An exit status is from the run with `-q`.

## 1. Behavior today

Measured on the Bazel-built USE home at `cb30547a`, `bazel build //use-assembly:use_home`, exit 0.

| Model | Command | Transcript | `-q` exit | `out/` |
| --- | --- | --- | --- | --- |
| `u16-slice.use` | `tla -check -tlc <TLC_JAR> out` | four `Error:` lines, `REAL_TYPE Counter::r`, `UNKNOWN_OPERATION Counter::boost`, `UNKNOWN_OPERATION Counter::drift`, `UNKNOWN_OPERATION Counter::Pos` | 4 | `tla-verdict.json` only, `outcome` `refused`, no `slice` key |
| `u16-slice.use` | `tla out` | the same four lines | 4 | `tla-verdict.json` only |
| `u14-neverfire.use` | `tla -check -tlc <TLC_JAR> out` | `tla: scope actions=Counter_new,Counter_tick left_alone=Counter::reset invariants=Small properties=none distinct_states=2 initial_states=1` | 0 | `NeverFire.tla`, `NeverFire.cfg`, `tla-verdict.json` |
| `plugins/TlaPlugin/model/tla-plugin.use` | `tla -check -tlc <TLC_JAR> out` | 12 `Error:` lines, the first `UNKNOWN_TYPE Component::mayUse` | 4 | `tla-verdict.json` only |
| `u16-empty.use` (`model Empty`, no class) | `tla -check -tlc <TLC_JAR> out` | `Error: tla: INTERNAL_ERROR core: a model without a pooled class lands in U3` | 2 | `tla-verdict.json` only |

Files: `spec-16-files/u16-slice.use`, `u16-slice-deadlock.use` (the same model with `checkDeadlock="true"` and the name `SliceDeadlock`), `u14-neverfire.use`, `u16-empty.use`, `script.cmd`, and the four transcripts `today-*.txt` with `today-u16-slice-verdict.json`.

`u16-slice.use` is the probe of the prototype. Class `Counter`, `objects="1"`, `step="new"`, attributes `n : Integer init: 0` and `r : Real init: 0.0`. Settings steps `tick` (`pre n < 3`, `n := n + 1`), `boost` (`pre r > 1.0`, `n := n + 2`) and `drift` (`r := r + 0.5`). Invariants `Small: n <= 4` and `Pos: r >= 0.0`. `domain_Integer="0..5"`.

## 2. Behavior required

Gate line: U16 is outside the claim harness. The line stays `claims live=72 pending=4 failed=0 surviving-mutants=0`.

### 2.1 `SlicerTest`, commit 3

Class `org.tzi.use.tla.read.slice.SlicerTest`, target `//plugins/TlaPlugin:it_SlicerTest`. It builds a `Draft` by hand from `Ir` records and calls `Slicer.slice(draft, Set.of())`. One case also enters through `ReadTestPort` with a `.use` model. Each case asserts the `Outcome` type, the status of each named element in `LoweredModel.slice().entries()`, and which elements remain in `LoweredModel.model()`. A refusal is asserted by its `RefusalCode` and its `site().element()`, never by its message text. Judge: the category table and the walk of `shape.md`, "Slicer". Every case fails on the parent of commit 4, because the class does not exist.

| # | Input `Draft` | Expected |
| --- | --- | --- |
| S1 | One `OnElement` per row of the category table, each on a kind its row lists, in a model with one more kept class | Each named element has the status of its row. `DATA_TYPE`, `SIGNAL` and `ENUM_TYPE` on a type give `Omitted(DEAD_DECLARATION)`. `INACTIVE_INVARIANT`, `NEGATED_INVARIANT` and `EXISTENTIAL_INVARIANT` give `Omitted(NOT_CHECKED)`. Every other row gives `RemovedByCode` whose `causes` hold the refusal |
| S2 | `ENUM_TYPE` on an attribute | `RemovedByCode` on the attribute, not an omission |
| S3 | `POSTCONDITION` on `C::op`, with a `PostconditionRef(C::op, post1)` in `elements` | `C::op` is `RemovedByCode`. `C::op::post1` is `RemovedByDependency(C::op)`. The `CallStep` of `C::op` is gone from `model.actions()`. `slice.removedSteps()` holds `C::op` |
| S4 | `REAL_TYPE` on `C::r`; a kept `CallStep` that reads `C::r` in a precondition; a kept invariant that reads `C::r` | The step and the invariant are `RemovedByDependency(C::r)` and absent from the model. A kept step that reads only `C::n` stays `Translated` |
| S5 | Transitive removal through a process: a `Processes` action of `P::run` that calls procedure `P::helper` by `ProcCall`, and `UNKNOWN_OPERATION` on an invariant that `P::helper` does not read, then a second draft where `P::helper` reads a refused attribute | First draft: `P::run` and `P::helper` are `Translated`. Second draft: `P::helper` is `RemovedByDependency(<attr>)`, `P::run` is `RemovedByDependency(P::helper)`, and the `Processes` action is absent |
| S6 | `GENERALIZATION` on class `B`; an association with an end on `B`; an invariant whose `ForAllObj` ranges over `B` | Attributes, operations and invariants of `B` are `RemovedByDependency(B)`. The association is `RemovedByDependency(B)`. The invariant of another class is `RemovedByDependency(B)` |
| S7 | `not_run`: `soilBodies` holds `C::reset`, which no step, init, invariant or query reaches | `C::reset` is `Omitted(NOT_RUN)`. `slice.whole()` is false. A query that nothing calls stays `Translated` |
| S8 | `SETTING_READS_REMOVED`: an `Always(C::q)` property whose query `C::q` reads a removed attribute. Repeat with a `StateConstraint(C::q)` reduction and with a refinement map of a removed attribute | `Refused`, one refusal `SETTING_READS_REMOVED` per case, naming the removed element |
| S9 | A code with no row (`IMPORTED_MODEL` as `OnModel`, and `SETTING_TWO_ROLES` as `OnElement`) next to one refusal that has a row; and a row code on a kind the row does not list (`POSTCONDITION` on an attribute) | `Refused` with every refusal of the draft, in draft order |
| S10 | Init projection: an init body whose top-level statements are `Create(c, C)`, `AssignAttr(c, C::n, 1)`, `AssignAttr(c, C::r, 1)` with `C::r` removed | `init#2` is `RemovedByDependency(C::r)` and is listed right after the init operation's entry. The projected `model.init()` keeps statements 0 and 1 |
| S11 | Init projection with a call: a top-level `ProcCall` to an operation whose body writes `C::n` and `C::r`, with `C::r` removed | `Refused`, `EMPTY_SLICE`, message reason `INIT_USES_REMOVED` |
| S12 | Init `await`: an init step whose `await` reads a removed attribute | `Refused`, `EMPTY_SLICE`, reason `INIT_USES_REMOVED`, naming the step's label |
| S13 | `INIT_OPERATION_REMOVED`: `ModelSettings.init` names an operation that a `RemovedByCode` row removes | `Refused`, `EMPTY_SLICE`, reason `INIT_OPERATION_REMOVED` |
| S14 | `NO_CLASS`: a draft with no pool, and a draft whose only class is removed | `Refused`, `EMPTY_SLICE`, reason `NO_CLASS`, site `-`. No `PluginError` |
| S15 | Order independence: S4's draft with its actions and invariants reversed | The same set of removed elements |
| S16 | A model with no refusal | Every entry `Translated` except `NOT_RUN` operations. The `Ir.Model` equals the input |

No case of this table ran as JUnit, because the class does not exist yet. The shell runs of 2.2 go through the same code paths as S3, S4, S7, S10 and S14 on the tried diffs. Read from the shape for the others.

Broken variants for this class: a slicer that keeps a refused precondition's operation (S4 fails), and a slicer that keeps an invariant that reads a removed attribute (S4 fails). Both are the variants of n-8 and n-9.

### 2.2 Shell claims, commit 5

Classes `org.tzi.use.tla.shell.TlaCommandTest` (target `//plugins/TlaPlugin:it_TlaCommandTest`) and `org.tzi.use.tla.tlc.TlcRunnerTest` (target `//plugins/TlaPlugin:it_TlcRunnerTest`). Judge: the transcript, the `-q` exit status and `tla-verdict.json`. Models go to `plugins/TlaPlugin/src/test/resources/models/` as `u16-slice.use`, `u16-slice-deadlock.use`, `u16-slice-property.use`, `u16-whole.use` and `u16-empty.use`, copied from `spec-16-files/`. Each claim below was measured on the two tried diffs.

| # | Claim | Model and command | Expected transcript | `-q` | `out/` and verdict file |
| --- | --- | --- | --- | --- | --- |
| C1 | n-10, partial pass | `u16-slice.use`, `tla -check -tlc J out` | `tla: slice removed=Counter::r(REAL_TYPE),Counter::boost(UNKNOWN_OPERATION),Counter::drift(UNKNOWN_OPERATION),Counter::Pos(UNKNOWN_OPERATION) omitted=none`, a scope line with `never_enabled=none distinct_states=5 initial_states=1`, and `Error: tla: PARTIAL_PASS the run did not cover Counter::r,Counter::boost,Counter::drift,Counter::Pos` | 3 | `Slice.tla`, `Slice.cfg`. `outcome` `partial_pass`. `slice` lists `Counter`, `Counter::n`, `Counter::r`, `Counter::tick`, `Counter::boost`, `Counter::drift`, `Counter::Small`, `Counter::Pos` once each, in that order, with the four removed ones carrying `code` |
| C2 | n-10, never-enabled action | `u14-neverfire.use`, `tla -check -tlc J out` | `tla: slice removed=none omitted=Counter::reset(not_run)`, `tla: scope actions=Counter_new,Counter_tick invariants=Small properties=none never_enabled=Counter::tick distinct_states=2 initial_states=1`, `Error: tla: PARTIAL_PASS the run did not cover Counter::reset,Counter::tick` | 3 | `never_enabled` is `["Counter::tick"]` |
| C3 | n-10, `-expect` matched | C1 with `-expect f`, `f` naming the four removed elements, one per line | no `PARTIAL_PASS` line | 0 | `outcome` `pass`, `unexpected` `[]`, `expected_translated` `[]` |
| C4 | n-10, `-expect` unmatched | C1 with `f` naming `Counter::r` only | `Error: tla: PARTIAL_PASS the run did not cover Counter::boost,Counter::drift,Counter::Pos` | 3 | `unexpected` lists those three |
| C5 | n-10, `-expect` with a translated element | C3 with `f` also naming `Counter::n` and `Counter::nosuch` | two plain lines `tla: expected Counter::n is translated` and `tla: expected Counter::nosuch is translated` | 0 | `expected_translated` lists both |
| C6 | n-10, `generated_partial` | `u16-slice.use`, `tla out` | the slice line, then `Error: tla: GENERATED_PARTIAL the spec leaves out Counter::r,Counter::boost,Counter::drift,Counter::Pos` | 3 | `Slice.tla` and `Slice.cfg` written. `outcome` `generated_partial`. `Slice.tla` holds the line `\* slice removed=... omitted=none` after the plugin's header line |
| C7 | n-10, `DEADLOCK_ON_SLICE` | `u16-slice-deadlock.use`, `tla -check -tlc J out` | `Error: tla: DEADLOCK_ON_SLICE SliceDeadlock: TLC found a deadlock on a slice that removed Counter::boost, Counter::drift; the full model may not deadlock` | 4 | no `.tla` or `.cfg`. `refusals` is that one refusal. `slice` present |
| C8 | n-10, `PROPERTY_ON_SLICE` | `u16-slice-property.use`, `tla -check -tlc J out`. Its `eventually` query `isThree` fails, and the slice removes `Counter::r` and the step `Counter::drift` | `Error: tla: PROPERTY_ON_SLICE SliceProperty: TLC found Eventually_Counter_isThree violated on a slice that removed Counter::drift; the full model may keep it`, then two `tla: deleted` lines | 4 | `tla-verdict.json` only |
| C9 | n-11, empty slice | `u16-empty.use`, `tla -check -tlc J out` | `Error: tla: EMPTY_SLICE -: the slice cannot run: NO_CLASS, the slice holds no class` | 4 | no `.tla` or `.cfg`. `outcome` `refused` |
| C10 | n-9, slice on every `Ok` | each model of C1, C2, C6 and the self-model | one `tla: slice` line per run, with or without `-check` | | `slice` key present |
| C11 | the self-model | `plugins/TlaPlugin/model/tla-plugin.use`, `tla -check -tlc J out` | the slice line, the scope line, `Error: tla: ONLY_INITIAL_STATES TlaPlugin: TLC found 1 distinct states, ...` | 4 | `refusals` is `ONLY_INITIAL_STATES` only. `slice` holds 8 translated classes |
| C12 | nearby case that keeps working | `u16-whole.use`, the C1 model without `r`, `boost`, `drift` and `Pos`, `tla -check -tlc J out` | `tla: slice removed=none omitted=none`, `tla: scope actions=Counter_new,Counter_tick invariants=Small properties=none never_enabled=none distinct_states=5 initial_states=1`, no `PARTIAL_PASS` line | 0 | `outcome` `pass`. Every slice entry `translated` |
| C13 | `TlcRunnerTest`, labelled graph. Inferred from the 5 states and 4 edges of C1 | `TlcRunner.check` with `TlcRunOptions(true, 120)` on the spec of C1 | | | `NoError.graph()` present. Every `Edge.action()` is `Counter_new` or `Counter_tick`. `edgesPerAction()` is `{Counter_new=1, Counter_tick=3}` |
| C14 | `TlcRunnerTest`, dump with a large state. Not run as a test. The self-model run of C11 overflowed the stack before the fix and passed after it, measured | `TlcRunner.readGraph` on a dot node line whose label holds 100,000 characters with escapes | | | returns a graph and raises no `StackOverflowError` |

The broken variant of n-10 is a reporter that gives status 0 to a partial pass. C1, C2 and C6 fail on it. The broken variant of n-11 is the head's `ModelAnalysis` path, which gives `INTERNAL_ERROR` and exit 2. C9 fails on it. Each claim of 2.2 fails on the parent of commit 6 with exit 0 or 4 where 3 is expected, or with no `slice` key.

### 2.3 `coverage.tsv`

Rows a-21, a-22, a-23, b-15, b-16, b-39, b-41, b-46, b-47 and b-62 change their predicate from `Refused(code, element)` to `Removed(code, element)`. Each model now reaches a slice: the element that holds the construct is `removed` with that code in `tla-verdict.json`, and the run goes on. The harness gains the predicate `Removed(code, element)`: the read port returns `Ok` and the slice entry of `element` is `RemovedByCode` whose first cause has `code`. The rows keep their mutations: a disabled code makes the element `translated`, so the predicate fails and the mutant dies. The rows whose element is `-` today (b-39, b-41, b-47, b-62) need the element name that the refusal site gives on the tried diff. `ExprRefusalsTest`, `EnabledRefusalsTest`, `ChoiceRefusalsTest` and `ProcedureRefusalsTest` read the same rows and change in the same way.

### 2.4 Existing tests whose expected output changes

Measured by `bazel test --config=ci //plugins/TlaPlugin:it //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test` on 16a plus 16b, exit 3: 32 of 53 targets pass and 21 fail. `it_StepsRefusalTest` and `it_TlaCommandTest` were rerun after the last change to `Slicer`, which puts the lowering refusals after `EMPTY_SLICE`. Every failure below is an expected output change. The test writer rewrites each expectation in commit 5, and none of them shows a defect of the tried diffs. The suite ran twice. The first run found the `Next` label defect of 3.2, which the second run no longer shows.

| Change | New expectation | Targets and cases |
| --- | --- | --- |
| A whole refusal by a code with a row becomes a slice | `tla out` prints the slice line and `GENERATED_PARTIAL`, exits 3, and writes the spec. The read port returns `Ok` whose slice holds the element as `RemovedByCode` with the code | `it_CallRecordClaimsTest` C6, C7. `it_ChoiceRefusalsTest` C5 to C8. `it_EnabledRefusalsTest` C5 to C7. `it_ExprRefusalsTest` a21 to a23. `it_ProcedureRefusalsTest` C3, C9, C10. `it_ProcessClaimsTest` C7, C12. `it_StepsShellTest` T3. `it_StepsIrTest` L11. `it_StepsRefusalTest`, 16 cases of `eachConstructIsRefusedWithItsCodeAndElement` and the `R21`, `R22`, `R29` to `R31` message cases. `it_ModelReaderTest` `lowering_refusesEveryElementU3StillRefusesInTableOrder`. `it_CollectionClaimsTest` `aSettingsStepParameterTakesItsDomainFromParamOrDomain...`. `it_SelfModelUseTest` |
| A choice in the init operation removes the init operation | `EMPTY_SLICE` with reason `INIT_OPERATION_REMOVED`, then the lowering refusal | `it_ChoiceRefusalsTest` C3, C4 |
| A model with no class | `EMPTY_SLICE` with reason `NO_CLASS`, exit 4, no `INTERNAL_ERROR` | `it_TlaCommandTest` S5. `it_ModelReaderTest` `lowering_aModelWithNoElementGivesOk`. `it_CoreStubsTest` S5, which must build its model-without-pool input by hand, because the read port no longer returns one. `it_VerdictFileTest` P8, whose internal error must come from another input |
| Every run that read the model prints the slice line | the transcript gains `tla: slice removed=... omitted=...` before any other `tla:` line | `it_TlaCommandTest` S4, U14_S3, U14_S5. `it_TlcRunnerTest` U14_S6 to U14_S8. `it_StepsShellTest` L12. `it_ExprClaimsTest` U14_S11 |
| An operation with a SOIL body and no role is `not_run` | `tla out` exits 3 with `GENERATED_PARTIAL`, and `tla -check` gives `partial_pass` | `it_TlaCommandTest` U14_S1_S10, U14_S2, U14_S4 |
| The scope line | `left_alone=` is gone and `never_enabled=` follows `properties=` | every test that matches the scope line, among them the `it_TlaCommandTest` cases above |
| The verdict file | `slice` on every run that read the model, `never_enabled` on every run that reached TLC, `generated_partial` and `partial_pass` where the slice is not whole | `it_VerdictFileTest` G1 to G4, K1, K2, P1 to P3, P5 to P7 |
| Claim rows | 11 claims fail in `it_ClaimRunPart0Test` (3), `Part1` (3) and `Part2` (5), and `it_StepClaimsTest` fails b-15 and b-16. The 10 rows of 2.3 account for 10 of the 11 failures. The log does not name the 11th row. The test writer finds it when the predicate `Removed` lands. Inferred | |

Targets that pass on the tried diffs and keep passing: `gate_test`, `unit_DriftTest`, `it_ArchitectureTest`, `it_ModelConformanceTest`, `it_ClosingRulesTest`, `it_ChoiceClaimsTest`, `it_ProcedureClaimsTest`, `it_RefinesClaimsTest`, `it_RefinesRefusalsTest`, `it_LivenessShellTest`, and the other targets that the table does not name.

## 3. Where the change goes

### 3.1 Commit 4, the slicer (`fix-16a.diff`)

| File | Change |
| --- | --- |
| `api/ElementRef.java`, `ElementKind`, `TypeRef`, `AssocRef`, `InvariantName`, `PostconditionRef`, `ConstantRef`, `InitStatementRef` | new, as `shape.md` gives them. `ClassRef`, `OpRef` and `Ir.AttrRef` implement `ElementRef`. `ClassRef.toString()` returns the name |
| `api/ElementStatus`, `Translated`, `Omitted`, `OmitReason`, `Removed`, `RemovedByCode`, `RemovedByDependency`, `SliceEntry`, `Slice`, `EmptySliceReason`, `LoweringRefusal`, `OnElement`, `OnModel`, `Draft` | new. `Slice`'s compact constructor holds the contracts of `shape.md` |
| `api/LoweredModel.java` | `LoweredModel(Ir.Model model, Settings settings, Slice slice)`. `leftAlone` is gone. Its one reader, the scope line, reads the `NOT_RUN` entries until commit 6 |
| `read/StateLowering.java` | returns a `Draft`. It lists every element in model order: types, then each class with its attributes, operations and postconditions, then associations, invariants and constants. It maps each refusal to `OnElement` when its site names exactly one element, else to `OnModel` |
| `read/Lowering.java` | `Slicer.slice(StateLowering.lower(...), disabled)` |
| `read/slice/Slicer.java`, `References.java`, `Refs.java` | new package `org.tzi.use.tla.read.slice`, which uses `api` only |
| `core/CheckPlanner.java` | unchanged. Its throw for a model with no pool is no longer reachable, because `Slicer` refuses `NO_CLASS` first |

### 3.2 Commit 6, the slice outcomes (`fix-16b.diff`, applied on top of 16a)

| File | Change |
| --- | --- |
| `api/Edge.java` | `Edge(StateId from, StateId to, String action)` |
| `api/StateGraph.java` | `edgesPerAction()` |
| `api/RunScope.java`, `ExpectedSlice.java` | new. `RunScope.of(Slice, GeneratedSpec, StateGraph, Optional<ExpectedSlice>)`. An action labels an edge when an edge label equals its name or starts with its name and `_`, which covers the `<base>_next` operator of a record or process set |
| `api/RunVerdict.java` | adds `Optional<Slice> slice`, `Optional<List<ElementRef>> neverEnabled`, `Optional<List<ElementRef>> unexpected`, `Optional<List<String>> expectedTranslated` |
| `api/GeneratedSpec.java` | adds `Map<String, ElementRef> sources`, filled by `Emitter` for each creation step, call step, call record set and process set |
| `api/Slice.java` | `text()`, the `removed=... omitted=...` text that the slice line and the header share |
| `core/Program.java`, `CheckPlanner.java`, `CoreTestPort.java` | `Program` carries the `Slice` |
| `core/Emitter.java` | the line `\* slice removed=... omitted=...` after the module header, inside the digested body. Each set of call records or processes gets a zero-arity operator `<base>_next == \E r \in <set> : <base>(r)`, and `Next` joins `<base>_next`. TLC labels an existential disjunct written inline in `Next` as `Next`, so without the operator no process edge names its action. Measured on a two-step process model: the labels were `Next` twice before the change and `Inc_run_next` twice after it |
| `tlc/TlcRunner.java` | reads the edge label. An edge without a label returns no graph, which refuses with `TLC_OUTPUT_UNKNOWN`. `DOT_NODE` is unrolled so that a long state label does not overflow the stack |
| `store/SpecWriter.java` | writes `slice`, `never_enabled`, `unexpected` and `expected_translated` |
| `shell/Reporter.java` | slice line, scope line with `never_enabled` in place of `left_alone`, `PARTIAL_PASS` and `GENERATED_PARTIAL` lines with status 3, and the plain `expected ... is translated` line |
| `shell/TlaCommand.java` | `-expect <file>`, which needs `-check`. Every `-check` run passes `TlcRunOptions(true, timeout)`. `ONLY_INITIAL_STATES` is decided before `RunScope`. A `Deadlock` or `PropertyViolated` with a non-empty `removedSteps` refuses with `DEADLOCK_ON_SLICE` or `PROPERTY_ON_SLICE` |

### 3.3 Root cause of the measured symptoms

- Whole refusal: `read/Lowering.java`, `lower`, returns `Refused` with every refusal whenever `Refusals.all()` is not empty. Nothing keeps the part of the model that lowered.
- `INTERNAL_ERROR` on a model with no class: `core/CheckPlanner.java`, `plan`, line 27, throws `PluginError` when `m.state().pools()` is empty. The input reaches it because nothing before the core checks for a pool.
- The self-model crash found on the way: `tlc/TlcRunner.java`, line 58, `DOT_NODE` uses `(?:[^"\\]|\\.)*`, which recurses once per character. The self-model's state label overflows the stack once every `-check` run reads the dump.

### 3.4 Shape changes that the tried diffs needed

Each is the smallest change. The implementer applies the shape and the test writer migrates the tests, or the lead amends the shape.

1. `Draft` gains `Set<OpRef> soilBodies`. Without it `Slicer` cannot tell an operation with a SOIL body from an uncalled query, so `NOT_RUN` cannot be decided from the `Draft` alone.
2. `References` is an instance built with the callee bodies, `References(Map<OpRef, Ir.Body>)`, not a set of static methods. The transitive writes of a call need the callee's body. `Ir.Refinement` replaces the shape's `Ir.RefinementMap`, which does not exist.
3. To keep the test sources compiling, the tried diff keeps `NoError(long, long, Optional<StateGraph>)`, keeps `TlcRunOptions(boolean dumpGraph, int)`, keeps `GeneratedSpec.actions` as `List<String>` with a 4-argument constructor, and keeps a 3-argument `Program` constructor. The shape has `NoError(long, long, StateGraph)`, `TlcRunOptions(int)`, `List<SpecAction> actions` and no extra constructors. Thirteen test call sites construct these. The test writer migrates them in commit 5, and the implementer then deletes the compatibility constructors.
4. `Naming` reserves `<base>_next` for each record and process set, so that a step label `next` cannot clash with it. The tried diff does not, and such a clash would fail in SANY as a `PluginError`, not in silence.
5. The `TLA_USAGE` text does not name `-expect`. The self-model owns that text, so the change goes through the model and the generator.

### 3.5 NullAway

NullAway runs at `ERROR` on `org.tzi.use.tla.read.slice` and reports no finding on the tried slicer. Measured. A planted `TABLE.get(RefusalCode.TLA_USAGE).effects()` in `Slicer` fails the build with `[NullAway] dereferenced expression 'TABLE.get(RefusalCode.TLA_USAGE)' is @Nullable`, and the build passes again once it is removed. The build changes are in `fix-16a-build.diff`:

- `build/model.toml`. The `m2_tla` resolution gains `com.uber.nullaway:nullaway:0.13.8`. The `plugins/TlaPlugin` module's `ep_flags` gain `-Xep:NullAway:ERROR` and `-XepOpt:NullAway:AnnotatedPackages=org.tzi.use.tla.read.slice`, and its `ep_path` gains `com.uber.nullaway:nullaway`.
- `build/java/BUILD.bazel`, the hand-written `java_plugin` `errorprone`, gains `@m2_tla//:com_uber_nullaway_nullaway`. `tools/buildgen/buildgen.py` names this file as hand-written. Without this line Error Prone answers `NullAway is not a valid checker name`.
- `REPIN=1 bazel run @m2_tla//:pin`, then `bazel run //tools/buildgen`, which regenerates `MODULE.bazel`, `build/m2_tla_install.json`, `build/generated/expected.json` and `plugins/TlaPlugin/BUILD.bazel`. `bazel run //tools/buildgen -- check` exits 0.
- NullAway 0.12.10, the version of the prototype, crashes on the pinned Error Prone 2.41.0 with `NoSuchMethodError` on `ASTHelpers.enclosingPackage`. Measured. 0.13.8 works.

## 4. Smallest change

Commit 4. Lower every element and keep every refusal. Map each refusal to the element its site names. Decide each element's status with one table lookup per refusal and a walk over the reference sets of the lowered elements, to a fixpoint. Project the init body, and refuse an empty slice with `EMPTY_SLICE` and its reason before the core runs.

Commit 6. Make TLC write the labelled state graph on every `-check` run and count the edges of each action. Decide `pass` or `partial_pass` with one pure function over the slice, the actions and the graph. Print the slice line on every run that read the model, and write the slice to the verdict file and the spec header. Refuse a deadlock or a property violation on a slice that removed a step.

Runs on the tried diffs, from the scratch worktree:

| Command | Exit | Result |
| --- | --- | --- |
| `bazel build //use-assembly:use_home` on 16a | 0 | |
| `bazel test --config=ci //plugins/TlaPlugin:it_ArchitectureTest :it_ModelConformanceTest :it_ClosingRulesTest :it_TlaCommandTest :unit :gate_test` on 16a | 3 | the three tests that fail on the head pass. `gate_test` and `unit_DriftTest` pass. `it_TlaCommandTest` fails in `S5_aModelWithNoElementReachesTheCoreAndEndsInAnInternalError` and `U14_S5_aModelWithNoStepKeyIsNoLongerAGreenRun`, the expected changes of 2.4 |
| `bazel build //use-assembly:use_home` on 16a plus 16b | 0 | |
| C1 to C9, C11 and C12 by hand on 16a plus 16b | 3, 3, 0, 3, 0, 3, 4, 4, 4, 4, 0 | as in 2.2. On the head, `u16-slice-property.use` exits 4 with `REAL_TYPE` and `UNKNOWN_OPERATION` |
| `bazel test --config=ci //plugins/TlaPlugin:it //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test` on 16a plus 16b | 3 | 21 of 53 targets fail, every one listed in 2.4 |
| `bazel build //use-assembly:use_home` on 16a alone, after the last `Slicer` change | 0 | |
| NullAway build changes, then `bazel run //tools/buildgen -- check` | 0 | |
| `bazel test --config=ci //plugins/TlaPlugin:gate_test :unit :it_ArchitectureTest :it_ModelConformanceTest :it_ClosingRulesTest` on 16a plus 16b plus the build changes | 0 | 5 of 5 pass |


## 5. What commits 7 to 9 must show

- `verify-tla-plugin-slice` replays every edge of TLC's labelled graph of `u16-slice.use` and of each corpus slice in USE on the full model, with `reset` and a shortest path, and reports 0 disagreements.
- The same skill reports at least one disagreement on a slicer that keeps `Counter::boost` without its precondition, and fails n-9 on a slicer that keeps `Counter::Pos`.
- `verify-tla-plugin-pipeline` passes n-10 and n-11 on the head, and fails on a reporter that gives status 0 to a partial pass and on the head's `ModelAnalysis` path.
- The `verify-tla-plugin` journeys whose status changes (a whole refusal that becomes a slice, the `left_alone=` scope line that becomes `never_enabled=`) are re-recorded, and `ci/verification-sync.sh` moves their sync commit.
- `corpus.tsv` gains `reached_tlc`, `removed`, `omitted`, `never_enabled` and `disagreements`, and meets every target of the plan: 37 of 44 rows reach TLC, 7 rows refuse with `EMPTY_SLICE`, 0 rows give `INTERNAL_ERROR`.
- The labelled dump costs at most 35% on the largest spec of the perf checks, measured, or the runner falls back to TLC's coverage with a `decisions.tsv` row.
- An issue holds the 51 NullAway findings of the head.

## 6. Found, not fixed

- An error other than `PluginError` inside `tla`, such as a `StackOverflowError`, ends the command thread. The spec files stay, no verdict file is written, and `use -q` exits 0. `TlaCommand.performCommand` catches `PluginError` only. Measured on the self-model before `DOT_NODE` was unrolled.
- `TlcRunner.readGraph`'s `DOT_NODE` overflows the stack on a large state label. The head reaches it only from the harness, which passes `TlcRunOptions(true, ...)`. 16b fixes it, because every `-check` run reads the dump from then on.
- TLC's `actionlabels` dump labels an existential disjunct written inline in `Next` as `Next`. Every action name that the harness or a skill reads from the dump is wrong for call records and processes until the `<base>_next` operator lands.
- `never_enabled` counts edges per action, so a process step that never fires inside a process that fires is not reported. The shape already says so.
- The `TLA_USAGE` text does not name `-expect`.

## 7. Round 2 decisions

The U16 tests ran against `fix-16-comb.diff` and eight targets failed. Each line settles one gap. `fix-16-comb2.diff` replaces `fix-16-comb.diff`. The test corrections are in `test-fixes-16.md`.

- D1, S11 to S14: an `EMPTY_SLICE` refusal comes first, followed by every refusal of the `Draft` in draft order. The reader sees why each element left. The diff is kept and the tests change.
- D2, S3 and S5: `slice.removedSteps()` holds each removed class and each removed operation that USE can run or that owns a step: an operation in `Draft.soilBodies`, the operation of a `CallStep`, `CallRecords` or `Processes` action, and each procedure of a `Processes` action, in model order. This is the operational reading of `shape.md`'s "OpRole is not Query". The diff changes.
- D3, S5: `RemovedByDependency` names the element that the removed element reads, writes or calls directly. A process that calls a removed procedure names the procedure, not the attribute the procedure reads. The walk reaches its fixpoint on direct references first. Only then do the transitive references of a call catch a callee that is no element of the walk. The diff changes.
- D4, U14_S5: an operation with no body is runnable, because USE runs it with `openter` and `opexit`, so it is `Omitted(NOT_RUN)` when nothing reaches it. `Draft.soilBodies` holds every operation that is not a query, which covers a SOIL body and no body. A query that nothing calls stays `Translated`. The diff changes.
- D5, U14_S2: the slice line lists omitted elements in model order, the order of `Draft.elements`. For `u14-nostep.use` this is `Counter::tick(not_run),Counter::reset(not_run)`. The test changes.
- D6, C6: the plugin's header line is the module's own comment, `\* generated by the USE TLA+ plugin; model <name>; digest <d>`. The slice comment follows it inside the digested body, as 3.2 says for `Emitter`. It is not the store's first line `\* Generated by the USE TLA+ plugin from <name>, digest ...`. The test changes.
- D7, b-41 and `ChoiceRefusalsTest` C3: an `either` in the init operation removes the init operation, so the slice is empty (2.4). b-41 therefore stays a refusal, with predicate `Refused(CHOICE_OUTSIDE_PROCESS, World::setup)`. 2.3 listed it by mistake. The predicate holds when the read port returns `Refused` and one refusal, after the leading `EMPTY_SLICE`, has that code and site. The disabled rule leaves `World::setup` translated, so the mutant dies. The test resources change.
- D8, b-53 and b-54: `LATE_PROCESS_CREATION` and `PROCESS_WITHOUT_INIT` come from `core/ModelAnalysis`, after the read port, and the slicer never sees them. They stay whole-model refusals of the plan stage, as before U16. The test changes.
- D9, `VerdictFileTest` P8: no model reaches a `PluginError` once `NO_CLASS` is refused. The test model `verdict/internal.use` is refused with `UNKNOWN_MODEL_ELEMENT` and exits 4, measured. P8 moves to the store port. `SpecWriter.writeVerdict` with a `RunVerdict` whose outcome is `INTERNAL_ERROR` replaces a stale `tla-verdict.json` with `outcome` `internal_error` and `exit_status` 2. The test changes.
- D10, claim-run parts 0, 1 and 2: each part fails one claim, b-41, b-53 and b-54 in that order. This is inferred from the row index modulo 3 and from the per-part count, since the harness does not print the claim ID. D7 and D8 settle them. The gate line stays `claims live=72 pending=4 failed=0 surviving-mutants=0`.
