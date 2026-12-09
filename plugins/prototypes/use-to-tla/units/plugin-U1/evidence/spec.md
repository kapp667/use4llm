# U1 Scaffold: spec

Goal: the production TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. U1 builds the six components behind their ports, the build and lint gate, the claim harness, the settings parser and the pipeline's refusals. U1 lowers no construct.

Inputs: `p2p/tla-plugin/shape.md` (cited as "shape"), `p2p/tla-plugin/plan.md`, section "U1 Scaffold" (cited as "plan"), the claim files, and `evidence/spike.txt` next to this file. Labels: measured (run for this spec), read (file and line), inferred.

## 1. Measured facts

| Fact | Evidence | Differs from the shape |
| --- | --- | --- |
| `-workers N` sets TLC worker threads, default 1 | `java -cp tla2tools.jar tlc2.TLC -help`: "-workers num ... defaults to 1" | no |
| `-tool` wraps every message in `@!@!@STARTMSG <code>:<level> @!@!@` ... `@!@!@ENDMSG <code> @!@!@` | help: "run in 'tool' mode, surrounding output with message codes"; Empty.tla run prints `@!@!@STARTMSG 2193:0 @!@!@` | no |
| `-metadir path` holds TLC's metadata, default `<spec dir>/states`. The folder is empty after a run that ends | help text; `ls -A meta2` after the run: 0 entries | no |
| The state dump flag is `-dump [dot[,actionlabels,colorize,constrained]] file`. `dot` writes the graph in GraphViz form | help text; `states.dot` starts with `strict digraph DiskGraph {` | the shape names no flag. `TlcRunner` uses `-dump dot,actionlabels <file>` |
| `-deadlock` turns deadlock checking OFF and overrides `CHECK_DEADLOCK` in the cfg. Checking is on by default | help: "if specified DO NOT CHECK FOR DEADLOCK ... When -deadlock is specified, config entry is ignored" | no. `TlcRunner` never passes it, and the cfg carries `CHECK_DEADLOCK` |
| An empty initial state set ends with exit 0 and "No error has been found" | Empty.tla run: exit 0, message 2190 "0 distinct states generated", 2199 "0 states generated, 0 distinct states found", 2193 | no. This is `VACUOUS_RUN` |
| TLC prints warning 2401 at level 3, "Please run the Java VM ... -XX:+UseParallelGC", on a JVM without the parallel GC | Empty.tla run without the flag: one 2401:3. With `java -XX:+UseParallelGC`: 0 | new. `TlcRunner` must start TLC with `-XX:+UseParallelGC`, or `TLC_WARNING` refuses every run |
| ArchUnit 1.3.0 fails a rule whose `that()` matches no class, unless `allowEmptyShould(true)` | spike `emptyRuleDefault`: AssertionError "... failed to check any classes"; with `allowEmptyShould(true)`: passes | the shape said "from memory". Now measured, same meaning |
| javac copies a `public static final String` or `int` constant read across packages into the reader. ArchUnit sees no dependency | `javap -c UsesConst.class`: `ldc #9 // String \\* generated16`, no reference to `StoreConst`; spike `constantReadIsInvisible`: no violation, the only dependency is `java.lang.Object` | the shape said "from memory". Now measured. A rule on the reader cannot see it, so R6 below checks the declaring side |
| ArchUnit 1.3.0 needs `slf4j-api` on the test classpath | first spike run: `NoClassDefFoundError: org/slf4j/LoggerFactory`, 3 of 3 tests failed; with `slf4j-api-2.0.12.jar`: 3 of 3 pass | new |
| Error Prone 2.41.0 runs as a javac plugin on Java 21 with `-Xlint:all -Werror` | spike main compile with the command of section 5: exit 0 | the shape left the release open. Pin 2.41.0 |
| `org.tzi.use.runtime` exists in use-gui only. `IPluginShellCmdDelegate` is `org.tzi.use.runtime.shell.IPluginShellCmdDelegate` with one method `void performCommand(org.tzi.use.main.shell.runtime.IPluginShellCmd)` | `javap` on the fork's `use-gui/target/classes` | no |
| `IPluginShellCmd` is `org.tzi.use.main.shell.runtime.IPluginShellCmd` (use-gui), not under `org.tzi.use.runtime`. Methods: `getCmd()`, `getCmdArguments()`, `getCmdArgumentList()`, `getSession()`, `getShell()`, `executeCmd(...)` | `find` on the classes; read: `use-gui/src/main/java/org/tzi/use/main/shell/runtime/IPluginShellCmd.java` | the shape implied `org.tzi.use.runtime..`. The shell row's `org.tzi.use.main..` already covers it, so `components.tsv` is unchanged |
| `Session` is `org.tzi.use.main.Session` (use-core), `public MSystem system()` | read: `Session.java` line 95 | no |
| `org.tzi.use.util.Log` is in use-core: `error(String)` line 192, `isErrorReported()` line 245. USE's shell reads `isErrorReported()` at `Shell.java` line 705 | read on the fork's `TLA+` source, a7888fc | no |
| `org.tzi.use.uml` is in use-core only | `ls` on the classes | no |
| `MSystem.constantValue(String)` returns the value or `null`. `hasConstantValues()` and `setConstantValues(Map)` exist | read: `MSystem.java` lines 750 to 763 on a7888fc. The fork's local `target/classes` predated them, so the check reads source | no |
| `MModel.constants()` returns `Map<String, Type>` (line 74), `refinement()` returns `Map<MAttribute, Expression>` (line 84) | read: `MModel.java` | no |
| Annotation values: `MElementAnnotation.getValues()` returns `Map<String, String>` (line 67) | read | no |
| ruff 0.16.9 on `ci`: 1 finding, FURB122 at `ci/translation-oracle/summarize.py:104` | spike.txt | no |
| shellcheck 0.10.0 (pip `shellcheck-py==0.10.0.1`) on the 18 `ci/*.sh`: 15 findings, SC2164 x5, SC2155, SC2046, SC2016, SC2015, SC2012 x2 each | spike.txt | no |

The fork's USE jars are not on any release. `.github/workflows/tla.yml` checks out kapp667/use4llm at `TLA+` into `use4llm/` and downloads USE 7.5.0 and `tla2tools.jar` (sha256 pinned). Nothing in CI builds the fork's jars today (read: `tla.yml` lines 28 to 91). See section 7, item 1.

## 2. Refusal codes U1 raises

One enum, `org.tzi.use.tla.api.RefusalCode`. Each constant carries its one message template. The error line is always `tla: <CODE> <element>: <message>`, written by `Reporter` through `Log.error`. `<element>` is `Site.element`, or `-` when no element applies. `RefusalCode` also declares every code that a row of `coverage.tsv` names, so that `ClaimParser` can type every row. Such a code takes as template the `construct` cell of its claim, followed by " is not supported."

| Code | Raised by | Element | Message template | Inventory row |
| --- | --- | --- | --- | --- |
| `TLA_USAGE` | `TlaCommand` | `-` | `usage: tla [-check] [-tlc <jar>] <outDir>` | |
| `NO_MODEL` | `Source.of` | `-` | `no model is loaded` | a-17 |
| `CONSTANTS_UNSET` | `Source.of` | the model name | `constants without values: <names in declaration order, comma separated>. Set them with the constants command first` | b-7 |
| `SETTING_UNKNOWN_KEY` | `SettingsParser` | the annotated element | `unknown @tla key '<key>'` | |
| `SETTING_BAD_VALUE` | `SettingsParser` | the annotated element | `@tla key '<key>' has the value '<value>', expected <syntax of section 3>` | |
| `SETTING_WRONG_ELEMENT` | `SettingsParser` | the annotated element | `@tla key '<key>' is not allowed on <element kind>; it belongs on <kind of section 3>` | |
| `SETTING_UNRESOLVED` | `SettingsParser` | the annotated element | `@tla key '<key>' names '<name>', which is not <a class / an operation / a parameter / a Boolean query> of the model` | |
| `SETTING_TWO_ROLES` | `SettingsParser` | `Class::op` | `operation has two roles: <role 1> and <role 2>` | |
| `SETTING_UNSUPPORTED` | `SettingsParser` | the annotated element | `@tla key '<key>' with value '<value>' is not supported` | |
| `FAIR_ON_CREATION` | `SettingsParser` | the class | `fairness on the environment's creation step cannot be stated` | 2.25 |
| `MAP_PARAMETER` | `SettingsParser` | `Class::op` | `settings step with Map parameter '<p>' has no finite domain` | 2.21 |
| `UNKNOWN_MODEL_ELEMENT` | `Lowering` (U1 form) | the element | `<element kind> is not lowered yet` | |
| `OUTPUT_UNWRITABLE` | `SpecWriter` | the directory | `output directory cannot be written` | |
| `OUTPUT_NOT_GENERATED` | `SpecWriter` | the file | `file exists and was not generated by the plugin` | |
| `OUTPUT_MIXED` | `TlcRunner` | the main module file | `spec files carry different digests` | |
| `TLC_JAR_MISMATCH` | `TlcRunner` | the jar path | `TLC jar is missing or its sha256 is not df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469` | 1.25 |
| `TLC_TIMEOUT` | `TlcRunner` | the main module | `TLC ran past <n> seconds` | |
| `TLC_OUTPUT_UNKNOWN` | `TlcRunner` | the main module | `unknown TLC message <code>: <first line>` | |
| `TLC_WARNING` | `TlcRunner` | the main module | `TLC warning <code>: <first line>` | |
| `VACUOUS_RUN` | `TlcRunner` | the main module | `TLC found 0 distinct states; the initial predicate admits no state` | 2.27 |

`InternalError` is the one exception. `Reporter` writes `tla: INTERNAL_ERROR <stage>: <message>`.

## 3. Settings meaning table

Sources: `prototypes/use-to-tla/TLA-PROTOCOL.md` lines 135, 142, 143, 144, 154 and 166 give the keys. Line 143 (E2) points to the key table at `prototypes/use-to-tla/analysis/phase-e.md` lines 81 to 105, which gives each key's element and meaning. Line 166 (S5) points to `analysis/roadmap.md` line 96. Element: M model, C class, O operation, I invariant. A list value is space-separated literals; a range is `lo..hi` with `lo <= hi`. Every key absent from this table is refused with `SETTING_UNKNOWN_KEY`. Every key on another element than its row is refused with `SETTING_WRONG_ELEMENT`.

| Key | On | Syntax | Meaning | Default when absent | Refused | Source |
| --- | --- | --- | --- | --- | --- | --- |
| `init` | M | `"C::op"` | `Init` is the state that operation `op` of class `C` reaches from the empty state | no `Init` from an operation (later stage decides) | `SETTING_UNRESOLVED` | protocol 144; phase-e 153 |
| `invariants` | M | `"every-state"` | every invariant is checked in every reachable state | `every-state` | `after-calls`, `after C::op`: `SETTING_UNSUPPORTED`; other: `SETTING_BAD_VALUE` | phase-e 93; protocol 133 |
| `domain_T` | M | T in `Integer`, `String`, `Boolean`. Value: range or list (`"1"`, `"-1..3"`, `"'a' 'b' 'z'"`) | the finite set of values a parameter or constant of type T ranges over | no domain for T | `domain_Real`: `SETTING_UNSUPPORTED`; T a class or enum: `SETTING_WRONG_ELEMENT`; empty, unparsable or wrong-typed value: `SETTING_BAD_VALUE` | phase-e 96, 103 |
| `bound_T` | M | as `domain_T` | every attribute of type T stays in the set (state constraint) | no bound | as `domain_T` | phase-e 97, 103 to 104 |
| `checkDeadlock` | M | `"true"` or `"false"` | TLC reports a state with no successor as a deadlock | `true` | other: `SETTING_BAD_VALUE` | roadmap 96; trap 3.7 |
| `view` | M | `"C::q"`, a query | TLC identifies states with the same value of `q` (VIEW) | no view | see open item 2 | roadmap 96; protocol 166 |
| `actionConstraint` | M | `"C::q"`, a Boolean query | TLC explores only steps whose after-state satisfies `q` (ACTION_CONSTRAINT) | none | see open item 2 | roadmap 96; protocol 166 |
| `refines` | M | | replaced by the fork's native `refines` clause | | `SETTING_UNSUPPORTED` | phase-e 98 |
| `objects` | C | integer >= 1 | the class's pool holds that many model values | the class has no pool | `0`, negative, not an integer: `SETTING_BAD_VALUE` | phase-e 83 |
| `step` | C | `"new"` | the environment may create an object of the pool in any state | no creation step | other value on C: `SETTING_BAD_VALUE`; `step="new"` with no `objects`: `SETTING_BAD_VALUE` | phase-e 88 |
| `symmetry` | C | `"true"` | the class's pool is symmetric (TLC SYMMETRY) | not symmetric | other value: `SETTING_BAD_VALUE`; on a class with no pool, or missing on another pooled class: `SETTING_BAD_VALUE` naming the class | phase-e 98, 107 |
| `domain` | C | | `objects undefined` domain of the prototype | | `SETTING_UNSUPPORTED` | phase-e 84 |
| `step` | O | `"call"` | the environment may call `op` on any pooled object, as one atomic step (`SettingsStep`) | not a step | `"new call"`: `SETTING_UNSUPPORTED`; other: `SETTING_BAD_VALUE` | phase-e 89 |
| `calls` | O | `"N"` or `"N reuse"`, N >= 1 | N call records may run `op` concurrently, step by step (`ConcurrentCalls`). With `reuse`, a finished record may call again | not concurrent | `SETTING_BAD_VALUE` | phase-e 91; phase-g 15 |
| `param_p` | O | as `domain_T`, typed by `p` | the step's argument `p` ranges over this set | `domain_T` of p's type | p not a parameter: `SETTING_UNRESOLVED`; p of Map type: `MAP_PARAMETER` | phase-e 87; phase-g 16 |
| `fair` | O; C with `step="new"` | `"weak"` or `"strong"` | WF or SF on the step | `NONE` | on a creation step: `FAIR_ON_CREATION`; other value: `SETTING_BAD_VALUE` | protocol 142, 154 |
| `angle` | O | `"true"` | the step's fairness is stated on `<<A>>_v` | off | other value: `SETTING_BAD_VALUE`; on an op with no step role: `SETTING_WRONG_ELEMENT` | roadmap 96 |
| `property` | O, a Boolean query | `always`, `eventually`, `infinitelyOften` | the query holds always, eventually, or infinitely often (`TemporalProperty`) | none | not a Boolean query: `SETTING_WRONG_ELEMENT`; other value: `SETTING_BAD_VALUE` | protocol 142 |
| `leadsTo` | O, a Boolean query `p` | `"q"`, a Boolean query of the same class | `p ~> q` | none | `q` unresolved: `SETTING_UNRESOLVED` | protocol 142 |
| `contract` | O | | contract-only operations of the prototype | | `SETTING_UNSUPPORTED` | phase-e 92 |
| `at` | I | `"quiescent"` | the invariant is checked only in states where no call is in progress | `every-state` (`At.EVERY_STATE`) | other: `SETTING_BAD_VALUE` | protocol 135 |
| `skip` | I, postcondition, association end | | would drop a check | | `SETTING_UNSUPPORTED` | phase-e 94 to 96 |

Role rules, each `SETTING_TWO_ROLES`: an operation has one `OpRole`. `step="call"` with `calls`, either one on a `process` operation (`MOperation.isProcess()`), and `fair` on a `process` operation (its fairness comes from `fair process`). A query with `step` or `calls` is `SETTING_WRONG_ELEMENT`.

## 4. Claims

Notation: `use` is `java -jar <USE home>/lib/use-gui.jar -nogui -q` with the plugin jar in `<USE home>/lib/plugins/`, fed the commands on stdin. "Error line" means a line of the command's own output. "No spec" means `outDir` holds no `.tla` and no `.cfg` after the run.

### 4.1 Shell and pipeline

| # | Input | Command or call | Expected |
| --- | --- | --- | --- |
| S1 | `probe-constants.use` loaded, no `constants` command | `tla out` (`-q`) | exactly one error line `tla: CONSTANTS_UNSET ConstProbe: constants without values: N, K. ...`; exit 2; no spec (plan, Result; b-7) |
| S2 | `mapempty.use` given to `open` | `tla out` | USE's parse error `mapempty.use:line 13:19 no viable alternative at input '{'`, then `tla: NO_MODEL -: no model is loaded`; exit 2; `out/` empty (plan, Live; a-17) |
| S3 | no model | `tla` with no argument, `tla -x out`, `tla -tlc` | `tla: TLA_USAGE -: usage: ...`; exit 2 |
| S4 | `probe-constants.use` with `constants N=2, K=Set{1}` (or as the shell takes them) | `tla out` | refusals from `SettingsParser` or `Lowering` only, each `UNKNOWN_MODEL_ELEMENT` or a setting code; no `CONSTANTS_UNSET`; exit 2; no spec |
| S5 | a model with no element at all (`model Empty`) | `tla out` | `tla: INTERNAL_ERROR core: ...` (the U1 core stages throw); exit 2; no spec |
| S6 | `out` is a file, or a directory without write permission | `tla out` on a model that reaches `SpecWriter` (fixture through the test ports) | `tla: OUTPUT_UNWRITABLE out: ...`; exit 2 |
| S7 | `out/ConstProbe.tla` holds hand-written text with no generated header | `tla out` refused by any stage | the file is unchanged, byte for byte; no line names it as deleted |
| S8 | `out/` holds `ConstProbe.tla` and `.cfg` with the generated header naming `ConstProbe` | `tla out` refused by any stage | both files deleted; one line per deleted file; exit 2 |
| S9 | `SpecWriter.write` with a `GeneratedSpec` whose file exists without header | call | `Refused(OUTPUT_NOT_GENERATED, <file>)`; the file unchanged |
| S10 | a `GeneratedSpec` fixture | `SpecWriter.write` twice into one directory | second call `Ok`; files identical; first line of each file is the header `\* Generated by the USE TLA+ plugin from <useName>, digest <sha256 hex of main.tla + cfg>` |
| S11 | `TlcRunner.check` on `Empty.tla` (`Init == x \in {}`) | call | `Refused(VACUOUS_RUN, Empty)` (plan, Unit) |
| S12 | a one-state spec (`Init == x = 0`, `Next == UNCHANGED x`, `CHECK_DEADLOCK FALSE` in the cfg) | `TlcRunner.check` | `Ok(NoError(1, 1, empty))`; no 2401 warning |
| S13 | the same with an invariant `x = 1` | call | `Ok(InvariantViolated("Inv", [state x=0]))` |
| S14 | a jar path that does not exist, and a jar with one byte changed | call | `Refused(TLC_JAR_MISMATCH, <path>)` for both |
| S15 | `main.tla` and `.cfg` with two digests | call | `Refused(OUTPUT_MIXED, ...)` |
| S16 | a TLC message code outside the runner's table (fixture text through the parser) | parse | `Refused(TLC_OUTPUT_UNKNOWN, ...)`; a level-3 message of a known code gives `TLC_WARNING` |
| S17 | any input | `TlcRunner.check` | the TLC command line holds `-XX:+UseParallelGC`, `-workers 1`, `-tool`, `-metadir <fresh dir>`; never `-deadlock`. The metadir is deleted after the run |

### 4.2 Settings parser

One test per row of section 3 for its valid value and one per refusal cell, on a model compiled by the test. Required cases, each reading the error line from the command's output (class 4.10):

| # | Annotation | Expected |
| --- | --- | --- |
| P1 | every key of the handover models (section 3 rows with a source) on `probe-constants.use`, `s5-s5.use`, `g1-locked.use`, `u9a-loop.use` | `Ok(Settings)` with the typed values; e.g. `domain_Integer="0..5"` gives `FiniteDomain{0,...,5}`, `calls="2 reuse"` gives `ConcurrentCalls(2, true, NONE, {})`, `param_amount="-1 1"` gives `{amount: {-1, 1}}` |
| P2 | `@tla(colour="red")` on a class | `SETTING_UNKNOWN_KEY` |
| P3 | `objects="0"`, `objects="x"`, `calls="0"`, `calls="2 again"`, `fair="medium"`, `domain_Integer="3..1"`, `domain_Integer=""`, `at="never"`, `checkDeadlock="no"`, `property="sometimes"` | each `SETTING_BAD_VALUE` naming the key |
| P4 | `objects="1"` on an operation; `fair="weak"` on an invariant | `SETTING_WRONG_ELEMENT` |
| P5 | `init="C::nope"`, `param_q` on an op without `q`, `leadsTo="nope"` | `SETTING_UNRESOLVED` |
| P6 | `step="call"` and `calls="2"` on one op; `step="call"` on a `process` op | `SETTING_TWO_ROLES` |
| P7 | `@tla(step="new", fair="weak")` on a class | `FAIR_ON_CREATION` (2.25) |
| P8 | `step="call"` on `op(m : Map(Integer, String))` | `MAP_PARAMETER` naming `m` (2.21) |
| P9 | `contract="true"`, `skip="true"`, `refines="atomic"`, `invariants="after-calls"`, `domain_Real="0..1"`, `step="new call"` | each `SETTING_UNSUPPORTED` |
| P10 | a model with three bad keys | three refusals in one `Refused`, all printed, one line each |
| P11 | `view="C::q"`, `actionConstraint="C::q"` on the model copy of `s5-s5.use` (b-25, b-26) | `Ok`, with `StateReduction.View` and `ActionConstraint` holding `OpRef(C, q)`; `Lowering` refuses them in U1 with `UNKNOWN_MODEL_ELEMENT` |

### 4.3 Architecture

`ArchitectureCaseTest` passes 15 cases: the 13 fixture cases of the shape's table (every row but "The real tree") and two more. `ArchitectureTest` passes on the main classes.

| Case | Fixture | Expected |
| --- | --- | --- |
| 14 | `ArchitectureRules.onlyAllowed(row of core)` evaluated on `read.ModelReader` only, without `allowEmptyShould(true)` | `AssertionError` whose message holds "failed to check any classes" |
| 15 | `store.StoreConst` declares `public static final String HEADER`; `core.CoreReadsConstant` returns `StoreConst.HEADER` | R2 reports nothing (measured); R6 fails on `StoreConst.HEADER` |

R6, added: `fields().that().arePublic().and().areStatic().and().areFinal().and(haveRawType primitive or String).should().beDeclaredInClassesThat().resideInAPackage("org.tzi.use.tla.api..")`, with `allowEmptyShould(true)`. A constant that javac inlines can then only come from `api`, which every row may use.

### 4.4 Claim harness and coverage

`coverage.tsv` row: `id	status	answered_by	unit	predicate	mutation	note`. Typed record:

```java
record CoverageRow(ClaimId id, ClaimStatus status, List<String> answeredBy, UnitId unit,
		ClaimPredicate predicate, Optional<String> mutation, String note)
enum ClaimStatus { PROVED, REFUSED }
record UnitId(int n)   // "U1" to "U13"
sealed interface ClaimPredicate permits VerdictEquals, DistinctStatesEqual, ReachableValuesEqual,
		InitialStateEqual, ValuesPerStateEqual, TraceLengthEqual, Refused
```

Predicate cell syntax: `VerdictEquals`, `DistinctStatesEqual(<n>)`, `ReachableValuesEqual(<projection>)`, `InitialStateEqual`, `ValuesPerStateEqual(<query>)`, `TraceLengthEqual(<n>)`, `Refused(<CODE>, <element>)`. `mutation` names a class of `org.tzi.use.tla.harness.mutations`, or is `-`. A unit is closed when its id is listed in `TlaPlugin/src/test/resources/closed-units.txt`, one `Un` per line. U1 adds `U1`. A row is live when its unit is listed, pending otherwise.

| # | Input | Expected |
| --- | --- | --- |
| H1 | the committed `coverage.tsv` | 76 rows: the 74 ids of `claims-a.tsv` and `claims-b.tsv` and `n-1`, `n-2`; each `unit` equals the plan's table |
| H2 | the committed files | live = 2 (a-17 `Refused(NO_MODEL, -)`, b-7 `Refused(CONSTANTS_UNSET, ConstProbe)`), pending = 74 |
| H3 | a copy with b-7's id changed to b-99 | coverage test fails naming b-7 and b-99 |
| H4 | a copy with a duplicated id | fails naming it |
| H5 | a copy where a live row has mutation `-` | fails naming the row |
| H6 | predicate `Refused(NO_SUCH_CODE, x)` or `Foo(3)` | `ClaimParser` fails naming the row |
| H7 | `closed-units.txt` holding `U13` and any pending row | fails (the U13 rule, tested now on a copy) |
| H8 | a-17 live: USE run of S2 | predicate holds; mutant `DisableRule(NO_MODEL)` makes the refusal absent, so the predicate fails and the harness counts the mutant killed |
| H9 | b-7 live: USE run of S1 and the in-process `ReadTestPort.read` with `NoConstants` | predicate holds; mutant `DisableRule(CONSTANTS_UNSET)` (guessed values) fails the predicate |
| H10 | a mutation that leaves the predicate true (test fixture) | harness reports `surviving-mutants=1` and fails |
| H11 | rows n-1 and n-2 | pending, units U11 and U7, predicates `ReachableValuesEqual(div-mod table)` and `ReachableValuesEqual(full state with pc)` |
| H12 | the harness run | writes one line `claims live=2 pending=74 failed=0 surviving-mutants=0` to `<work>/claims.txt` |

### 4.5 Formal and live checks of the unit

- Live, `verify-tla-plugin`: claim S2 as a journey in the real shell.
- Formal, `verify-tla-plugin-pipeline`: every case of model loaded or not (2), constants set or not (2), output directory writable or not (2), existing file absent, generated or hand-written (3): 24 cases. Pass: each refusal exits 2 with its error line, no generated file remains, no hand-written file changes. A writable case with a model and its constants set reaches `Lowering`, which refuses in U1, so it too exits 2 with no spec. Broken variant: `TlaCommand` without the `SpecWriter.clear` call must fail on the "generated file present" cases.

## 5. Build and gate

Layout under `TlaPlugin/`:

```
TlaPlugin/
  gate.sh
  libs.tsv                     name, url, sha256 of each jar below
  useplugin.xml                <commands><command shellcmd="tla" class="org.tzi.use.tla.shell.TlaCommand" .../></commands>
  src/main/java/org/tzi/use/tla/{api,shell,read,core,store,tlc}/
  src/test/java/org/tzi/use/tla/{arch,harness,shell,read,core,store,tlc}/
  src/test/fixtures/java/org/tzi/use/{tla/...,umlx/Lookalike.java}
  src/test/resources/{components.tsv,coverage.tsv,closed-units.txt,tlc/Empty.tla,...}
```

`libs.tsv` (sha256 measured, spike.txt): `archunit-1.3.0.jar` 5362404c...cb26, `slf4j-api-2.0.12.jar` a79502b8...ed47, `junit-platform-console-standalone-1.11.4.jar` b016ef6b...a2fc, `error_prone_core-2.41.0-with-dependencies.jar` 9626b872...f687, all from `https://repo1.maven.org/maven2/`. Full hashes in spike.txt.

Main compile:

```
javac --release 21 -encoding UTF-8 -Xlint:all -Werror \
  -XDcompilePolicy=simple --should-stop=ifError=FLOW \
  -processorpath error_prone_core-2.41.0-with-dependencies.jar '-Xplugin:ErrorProne' \
  <the ten -J--add-exports/-J--add-opens flags of spike.txt> \
  -cp <use-core.jar>:<use-gui.jar> -d <work>/main @main-sources.txt
```

Test compile: `javac --release 21 -encoding UTF-8 -proc:none -cp <work>/main:<use jars>:archunit:junit-console -d <work>/test` over `src/test/java` and `src/test/fixtures/java`. Jar: `jar cf <work>/TlaPlugin.jar -C <work>/main . useplugin.xml`. Tests: `java -jar junit-platform-console-standalone-1.11.4.jar execute --disable-banner --details=summary -cp <work>/main:<work>/test:<use jars>:archunit:slf4j --scan-classpath <work>/test`.

Lint: `pip install ruff==0.16.9 shellcheck-py==0.10.0.1` into `<work>/py`, then `ruff check ci` and `shellcheck $(git ls-files 'ci/**/*.sh' 'ci/*.sh')`. U1 fixes the 1 ruff and 15 shellcheck findings, or disables one finding with a comment that gives the reason.

`gate.sh` contract:

| Item | Value |
| --- | --- |
| Arguments | `gate.sh <USE home> <tla2tools.jar> <work dir>`. `<USE home>` holds `lib/use-core-*.jar` and `lib/use-gui.jar` of the fork's `TLA+` build |
| Steps, in order | fetch and check `libs.tsv`; main compile; test compile; jar; JUnit; ruff; shellcheck; print `<work>/claims.txt` |
| Output | one line `gate: <step> ok` per step, then the claims line as the last line |
| Pass | exit 0, last line `claims live=2 pending=74 failed=0 surviving-mutants=0` |
| Fail | the failing step's output, then `gate: <step> FAILED`, exit 1. Wrong arguments: usage line, exit 2 |

CI: a job `tla-plugin` in `.github/workflows/tla.yml` sets up Java 21 and Python, gets the fork's jars (open item 1) and `tla2tools.jar`, runs `TlaPlugin/gate.sh`, and passes only when the last line is the pass line.

## 6. Root shape and order

| Order | Files | Testable by |
| --- | --- | --- |
| 1 | `api`: `Outcome`, `Ok`, `Refused`, `Refusal`, `Site`, `SourcePos`, `NonEmptyList`, `RefusalCode`, `InternalError`, `Settings` and its records, `LoweredModel`, `SpecFiles`, `GeneratedSpec`, `Module`, `ModuleName`, `TlcVerdict`, `State`, `StateGraph`, `TlcRunOptions`, `Ir.Model` with empty-capable lists | compile; R6 |
| 2 | `components.tsv`, `arch/` tests, fixtures | `ArchitectureCaseTest` 15 cases |
| 3 | `store/SpecWriter` | S6 to S10 |
| 4 | `tlc/TlcRunner` | S11 to S17 |
| 5 | `read/`: `Source` (`of(Optional<MModel>, ConstantValues, Set<RefusalCode>)` raises `NO_MODEL` and `CONSTANTS_UNSET`), `SessionReader`, `SettingsParser`, `Lowering` (one `switch` whose only branch is `default`: one `UNKNOWN_MODEL_ELEMENT` per element of each allow-list accessor, in table order; a model with no element gives `Ok`), `ModelReader`, `ReadTestPort` | P1 to P11 |
| 6 | `core/`: `TlaGenerator`, `CoreTestPort`, `Program`, `CheckedModel` stubs; each stage throws `InternalError("<stage> lands in U3")` | S5 |
| 7 | `shell/`: `TlaCommand`, `Reporter`; `useplugin.xml` | S1 to S4, S7, S8 |
| 8 | `harness/`: `ClaimParser`, `CoverageRow`, `ClaimPredicate`, `Mutation`, `ClaimHarness`, `coverage.tsv`, `closed-units.txt` | H1 to H12 |
| 9 | `gate.sh`, CI job, lint fixes | the pass line in CI |

## 7. Open questions

1. **The fork's jars in CI.** No step builds the fork's `use-core` and `use-gui` jars. Recommendation: the `tla-plugin` job runs `mvn -B -q -DskipTests package` in the `use4llm/` checkout and passes `use4llm/use-gui/target` as `<USE home>` through a small `lib/` layout. Inferred, not run.
2. **`view` and `actionConstraint` values.** The prototype took raw TLA+ text (`roadmap.md` line 96). Raw TLA+ in the model is a hand-written part of the spec, which use-mode forbids. Recommendation: the value names a query of the model, lowered by `ExprLowering` in U13; an action constraint reads the after-state only, which covers b-26 ("k after a step is at most 1"). U1 parses `"C::q"` into `OpRef`.
3. **`a-17`'s in-process path.** `ReadTestPort.read` takes an `MModel`, and a-17 has none. Recommendation: `Source.of` takes `Optional<MModel>`, and `ReadTestPort.read` takes `Optional<MModel>` too, so `NO_MODEL` and its `DisableRule` run in process. A shape change to the port signature.
4. **Codes of later units.** U1 declares every code that `coverage.tsv` names so that each predicate is typed. Their templates come from the claims' `construct` cell until their unit writes a better one.

## 8. Gaps found and not fixed

- The fork's local `use-gui/target/classes` was older than a7888fc (no `constantValue` in `MSystem.class`). The USE names were checked on source; the live journeys S1 and S2 were not run for this spec.
- The 24 cases are 2 x 2 x 2 x 3. A case with no model and "constants set" cannot occur in USE, so the formal check runs it as the no-model case under each constant value; the plan does not say this.
- `probe-constants.use` declares `N : Integer` and `K : Set(Integer)` (read, lines 6 to 8). The exact shell syntax of the `constants` command for S4 is taken from the `verify-constants` skill.

## 9. Decisions on section 7

1. Accepted. The `tla-plugin` job reuses the `kapp667/use4llm` checkout and the Maven cache that `.github/workflows/tla.yml` already has, runs `mvn -B -q -DskipTests package` there, and lays out `lib/use-core-*.jar` and `lib/use-gui.jar` as `<USE home>`.
2. Accepted. `view` and `actionConstraint` name a query `"C::q"` of the model. U1 parses it into `OpRef`. Raw TLA+ text in either key is refused with `SETTING_BAD_VALUE`.
3. Accepted. `Source.of` and `ReadTestPort.read` take `Optional<MModel>`. The shape's port signature changes in the same commit as the code.
4. Accepted. U1 declares every code that `coverage.tsv` names. A code's message comes from its claim's `construct` cell until its own unit writes the final text.
5. Gap 8.2. The formal check counts a case with no model as one case for each constant value, so all 24 cases run.
6. Gap 8.4. The prototype keys that no claim proves stay refused with `SETTING_UNSUPPORTED`. An explicit refusal keeps the plugin from being wrong in silence.

## 10. Notes after the tests

1. The claim harness (`ClaimParser`, `CoverageRow`, `ClaimPredicate`, `Mutation`, `ClaimHarness` and the mutations) is test code under `src/test/java`.
2. Measured on the real shell: a failed `open` keeps the previous model, and `-q` prints nothing but exits 2 after an error. S1 to S3 therefore read error lines from a run without `-q` and take the exit code from a `-q` run with a loaded model. The tests encode this; they win over sections 4.1's wording.
3. The tests fix the entry points the spec left open: `ModuleName.of` returns `Outcome<ModuleName>`; `TlcRunOptions(boolean dumpGraph, int timeoutSeconds)`; `TlcRunner.commandLine(SpecFiles, Path jar, Path metadir, TlcRunOptions)` returns `List<String>`; `TlcRunner.parse(String toolOutput, String mainModule)` returns `Outcome<TlcVerdict>`; `State.values()` is a `Map<String,String>`; `ModelSettings.checkDeadlock()`; `FiniteDomain.values()` is a `List<Object>`; `ClassRef(String)`, `OpRef(ClassRef, String)`; `NoConstants()`; `Valued(Map<String,Value>)`; `SettingsParser.parse(Source, Set<RefusalCode>)`; `ReadTestPort.read(Optional<MModel>, ConstantValues, Set<RefusalCode>)`; `org.tzi.use.tla.api.InternalError`. The tests are the reference for every signature.
4. `gate.sh` runs the JUnit console with these system properties: `tla.use.home` (a USE release home whose `lib/use-gui.jar` is the fork's jar, with `etc/` and `oclextensions/`), `tla.plugin.jar`, `tla.tlc.jar`, `tla.work`, and optionally `tla.handover` and `tla.plan`. Its classpath holds `<work>/main` (a directory, not only the jar), `<work>/test`, `src/test/resources`, the USE jars, ArchUnit, `slf4j-api-2.0.12` and the JUnit console.
5. `<USE home>` in CI: unzip the USE 7.5 release that `tla.yml` already fetches, then put the fork's freshly built `use-gui.jar` and `use-core` jar in its `lib/`.
