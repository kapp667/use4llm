# Production shape of the TLA+ plugin

This document fixes the shape of the plugin that generates a TLA+ spec from a transformed USE model. It holds no code. The plugin lives in `plugins/TlaPlugin/` of kapp667/use4llm, next to USE. It is a USE plugin jar with a `useplugin.xml`, built against the use-core and use-gui jars of the same `TLA+` branch, on Java 21. Every claim below is labelled. "Read" means a file of the handover or the USE checkout says it. "Inferred" means this document concludes it and no run backs it.

## The rule every module follows

A module returns a result or a refusal. It never prints, never logs a warning, and never returns a partial result. A slice is not a partial result. It is an `Ok` whose `LoweredModel.slice` gives every element of the model one status (see `Slicer`). One module, `Reporter` in the shell component, writes to the console. A refusal is a value, not an exception. A throwable inside the plugin, an `Error` included, is a plugin bug and reaches the user as an internal error. USE's shell sets the exit status of a `-q` run by one rule: 2 when an error with no status was logged, else the largest status reported with `Log.error(message, status)`, else 1 when the final check failed, else 0 (read: `Log.quietExitStatus` and `Shell.cmdExit`). An explicit `exit`, `q` or `quit` runs the final check first. `Reporter` writes each refusal and each verdict through `Log.error(message, status)` with the status of its outcome, so each outcome of "Outcomes and the verdict file" gives its own `-q` exit status, and a CI job tells them apart with no console text. Without `-q`, USE exits 0 after an error (inventory 3.17), so a script reads the error lines or the verdict file. When USE itself logs an error with no status, such as its final check blocked by constants with no values, the run exits 2 while `tla-verdict.json` keeps the plugin's own outcome: the file names what the plugin decided, and the status names what the whole run gave (#271).

## Pipeline

Each arrow is a pure function, except the first and the last three. The first column names the package of the component, and a change of component crosses a port.

```
read   Session (USE) --SessionReader--> Source
read   Source --SettingsParser--> Settings
read   Source + Settings --Lowering--> Draft              the lowered elements and every lowering refusal with its element
slice  Draft --Slicer--> LoweredModel                     ModelReader.read returns it, with its Slice
core   Ir.Model + Settings --ModelAnalysis--> CheckedModel
core   CheckedModel + Settings --CheckPlanner--> Program
core   Program --Emitter--> GeneratedSpec                 TlaGenerator.generate returns it
store  GeneratedSpec --SpecWriter.write--> SpecFiles     (on a refusal or a throwable: SpecWriter.clear)
store  RunVerdict --SpecWriter.writeVerdict--> out/tla-verdict.json   (every run that names an output folder)
tlc    SpecFiles --TlcRunner.check--> TlcVerdict         (only with -check)
shell  any Outcome --Reporter--> console and USE's error flag
```

Each stage collects every refusal it finds. The pipeline stops at the first stage that refuses, because the next stage's input does not exist. `Lowering` is the one exception. It hands its refusals to `Slicer` inside its `Draft`, and `Slicer` turns each into an element status or refuses the whole model. Rules whose errors must print together therefore sit in one stage, as claim b-62 needs (see `Lowering`).

## Components and ports

A component is one Java package. It exposes only its port. Every other class in it is package-private, or public only for the types of its test port. Only the shell uses another component's port, so the shell is the one place that orders the stages. The one exception is the USE adapter, which calls the slicer's port `Slicer` inside `ModelReader.read`.

| Component | Package | Port it offers | Ports it uses | Modules inside | May depend on, besides `java..`, `org.tzi.use.tla.api..` and its own package |
| --- | --- | --- | --- | --- | --- |
| Shell | `org.tzi.use.tla.shell` | `TlaCommand`, as USE's `IPluginShellCmdDelegate`, which `useplugin.xml` names | `ModelReader`, `TlaGenerator`, `SpecWriter`, `TlcRunner` | `TlaCommand`, `Reporter` | `org.tzi.use.runtime..`, `org.tzi.use.main..`, `org.tzi.use.util.Log`, and the four ports it uses |
| USE adapter | `org.tzi.use.tla.read` | `ModelReader`. Test port: `ReadTestPort` | `Slicer` | `SessionReader`, `Source`, `SettingsParser`, `StateLowering`, `ExprLowering`, `BodyLowering`, `StdOps` | `org.tzi.use.uml..`, `org.tzi.use.main..`, `com.google.common.base.Optional`, and the port it uses |
| Slicer | `org.tzi.use.tla.read.slice` | `Slicer` | none | `Slicer`, `References`, the walk and the init projection | nothing else |
| Core | `org.tzi.use.tla.core` | `TlaGenerator`. Test port: `CoreTestPort` | none | `ModelAnalysis`, `Naming`, `CheckPlanner`, `Emitter`, `Prelude` | nothing else |
| Spec store | `org.tzi.use.tla.store` | `SpecWriter` | none | `SpecWriter` | nothing else |
| Model checker | `org.tzi.use.tla.tlc` | `TlcRunner` | none | `TlcRunner` | nothing else |
| Port types | `org.tzi.use.tla.api` | the types that the port signatures carry | none | none. Records, enums and sealed interfaces only | nothing else |

The USE package names are from memory. The scaffold unit checks them on the USE jars.

`slice` is its own component, with its own row in the self-model and in `components.tsv`. Its `may_use` is empty, so it depends on `java..`, `org.tzi.use.tla.api..` and its own package only. The slicer therefore works on `Ir` alone and never on a USE object. `Slicer` is its one public class. `Draft` and `LoweringRefusal` are the types that the `Slicer` port carries, so they live in `org.tzi.use.tla.api`. NullAway runs on `org.tzi.use.tla.read.slice` at `ERROR`, with no finding allowed. The rules check the new rows as follows.

| Rule | What it checks on `slice` and `read` |
| --- | --- |
| R1 | The package list gains `org.tzi.use.tla.read.slice`, so a slicer class resides in a component |
| R2 | The `slice` row allows `java..`, `org.tzi.use.tla.api..` and `org.tzi.use.tla.read.slice` only. The `read` row's `ports_used` gains `org.tzi.use.tla.read.slice.Slicer`, so a `read` class may call `Slicer` and no other slicer class |
| R3 | `slices().matching("org.tzi.use.tla.(*)..")` puts `read` and `read.slice` in one ArchUnit slice, so R3 sees no edge between them. R2 on the `slice` row forbids the edge from `slice` to `read` |
| R5 | Its packages become exact: `resideOutsideOfPackages("org.tzi.use.tla.read", "org.tzi.use.tla.shell")`. An edit to the `slice` row then cannot open USE to the slicer |
| R7a, R7b, R14 | One rule per row, on the row's exact package, so they check the `slice` row with no effect and no effect owner |
| R8 | `Slicer` is a root, because `port-signatures.tsv` lists it. Every other slicer class is package-private |
| Self-model `R2_OnlyShellUsesPorts` | A component that uses a port is the shell, or is `read` and uses only the port `org.tzi.use.tla.read.slice.Slicer` |
| Self-model `R7_PureCoreAndApi` | Covers `slice` as well: `slice` has no effect |

### Port signatures

```java
// org.tzi.use.tla.api
record LoweredModel(Ir.Model model, Settings settings, Slice slice)   // the USE adapter's output, the core's input. model and settings: the kept elements only. slice: the status of every element of the full model. An operation that no kept element reaches is Omitted(NOT_RUN) in slice
record SpecFiles(Path main, Optional<Path> atomic, Path cfg)

// org.tzi.use.tla.read
public final class ModelReader {
	static Outcome<LoweredModel> read(Session session)
	static Optional<String> modelName(Session session)   // empty with no model
}
public final class ReadTestPort {                        // test only
	static Outcome<LoweredModel> read(Optional<MModel> model, ConstantValues constants, Set<RefusalCode> disabled)
}

// org.tzi.use.tla.read.slice
public final class Slicer {
	static Outcome<LoweredModel> slice(Draft draft, Set<RefusalCode> disabled)   // the port that ModelReader.read and ReadTestPort.read call
}

// org.tzi.use.tla.core
public final class TlaGenerator {
	static Outcome<GeneratedSpec> generate(LoweredModel input)
}
public final class CoreTestPort {                        // test only
	static Outcome<Program> plan(LoweredModel input, Set<RefusalCode> disabled)
	static Program withModel(Program program, Ir.Model changed)
	static GeneratedSpec emit(Program program)
}

// org.tzi.use.tla.store
public final class SpecWriter {
	static Outcome<SpecFiles> write(GeneratedSpec spec, Path outDir)
	static Outcome<List<Path>> clear(String useName, Path outDir)   // the deleted files
	static Outcome<Path> writeVerdict(RunVerdict verdict, Path outDir)   // out/tla-verdict.json, through a temporary file and an atomic move
	static Outcome<List<Path>> deleteVerdict(Path outDir)               // the stale verdict file, at the start of a run
}

// org.tzi.use.tla.tlc
public final class TlcRunner {
	static Outcome<TlcVerdict> check(SpecFiles files, Path jar, TlcRunOptions options)
}
```

| Port | Input | Output | Refuses | Never |
| --- | --- | --- | --- | --- |
| `ModelReader.read` | the USE session | the sliced model, its settings and its `Slice` | `NO_MODEL`, `CONSTANTS_UNSET`, every code of `SettingsParser`, every lowering refusal that the category table of `Slicer` does not cover, `SETTING_READS_REMOVED` and `EMPTY_SLICE` | compiles text, returns a USE object, disables a rule, or returns a `Slice` in which an element has no status or two |
| `Slicer.slice` | the `Draft` of `Lowering` and the disabled codes | the sliced model, its settings and its `Slice` | see `Slicer` | reads a USE object, or is called from a component other than `read` |
| `ModelReader.modelName` | the USE session | the name of the loaded model | nothing | reads more than the name |
| `ReadTestPort.read` | a model that the test compiled, constant values that USE's `constants` command may refuse (b-5), and the disabled codes | as `ModelReader.read` | as `ModelReader.read`, less the disabled codes | is used by a main class other than itself (R4) |
| `TlaGenerator.generate` | `LoweredModel` | `GeneratedSpec` | every code of `ModelAnalysis`, `Naming` and `CheckPlanner` | writes a file, runs TLC, prints, catches a refusal, holds state between calls, or imports a USE type. It throws `PluginError` only when a stage broke its contract |
| `CoreTestPort.plan`, `CoreTestPort.emit` | as `generate`, split before `Emitter` | `Program`, `GeneratedSpec` | as `generate`, less the disabled codes | is used by a main class other than itself (R4). `emit` applied to `plan(x, Set.of())` gives what `generate(x)` gives |
| `CoreTestPort.withModel` | a `Program` and a changed `Ir.Model` | the `Program` with that IR, its `Names` and its plan | nothing | runs `ModelAnalysis`. It is the one way to put an unchecked IR in a `Program` |
| `SpecWriter.write`, `SpecWriter.clear`, `SpecWriter.writeVerdict`, `SpecWriter.deleteVerdict` | see `SpecWriter` | `SpecFiles`, the deleted files, the verdict file | see `SpecWriter` | see `SpecWriter` |
| `TlcRunner.check` | see `TlcRunner` | `TlcVerdict` | see `TlcRunner` | see `TlcRunner` |

Every stage that refuses takes the set of disabled codes. `ModelReader` and `TlaGenerator` pass `Set.of()`. Only the test ports pass another set, so no production call can skip a rule.

### Why `Lowering` stays in the USE adapter

`Ir.Model` is the plugin-owned snapshot of the model. It holds no USE object and only what the plugin can mean. A second snapshot, a copy of USE's model taken before lowering, is rejected for three reasons:

- The copier must switch over USE's statement and expression classes, with the refusing `default` branch and the reflection test over `MModel`'s accessors. `Lowering` would then switch over the copy's variants. The choice of accepted constructs would sit in two switches.
- The copy needs one record per USE class it accepts, which is the set that `Lowering` accepts. It adds a layer and removes no branch.
- `ExpStdOp` and `ExpQuery` take their meaning from their operand and range types. The copy would carry the same `OpKey`, so `StdOps` would move unchanged.

The USE adapter keeps the parse from USE's classes into `Ir`. Every rule over the whole model, every TLA+ name and all TLA+ text are in the core.

### The architecture test

The architecture test is an ArchUnit test, `com.tngtech.archunit:archunit-junit5:1.3.0`, the version that the fork pins in `use-core/pom.xml` and `use-gui/pom.xml` (read). ArchUnit reads the compiled classes, not the source text. It therefore sees a call to a class of the same package that has no import. It sees no comment and no unused import. Its package pattern `org.tzi.use.uml..` matches `org.tzi.use.uml` and its subpackages, and stops at a dot, so it does not match `org.tzi.use.umlx`.

The component table becomes `plugins/TlaPlugin/src/test/resources/components.tsv` in U1. From U2 on, a generator writes it from the self-model in `plugins/TlaPlugin/model/`, and the gate fails when the committed file differs from the regenerated one. The generated file sorts its rows by component name. The test builds its rules from these rows:

```
component	package	ports_used	may_use
api	org.tzi.use.tla.api		
core	org.tzi.use.tla.core		
read	org.tzi.use.tla.read	org.tzi.use.tla.read.slice.Slicer	com.google.common.base.Optional,org.tzi.use.main..,org.tzi.use.uml..
shell	org.tzi.use.tla.shell	org.tzi.use.tla.core.TlaGenerator,org.tzi.use.tla.read.ModelReader,org.tzi.use.tla.store.SpecWriter,org.tzi.use.tla.tlc.TlcRunner	org.tzi.use.main..,org.tzi.use.runtime..,org.tzi.use.util.Log
slice	org.tzi.use.tla.read.slice		
store	org.tzi.use.tla.store		
tlc	org.tzi.use.tla.tlc		
```

A `ports_used` entry is the full name of one class. A `may_use` entry that ends in `..` is a package and its subpackages, and any other entry is the full name of one class. Every row may also use `java..`, `org.tzi.use.tla.api..` and its own package.

```java
// plugins/TlaPlugin/src/test/java/org/tzi/use/tla/arch/
record ComponentRow(String name, String pkg, Set<String> portsUsed, Set<String> mayUse)
final class ComponentTable {
	static List<ComponentRow> load()                                  // throws on a malformed row
	static DescribedPredicate<JavaClass> allowedFor(ComponentRow row) // java.., api.., own package, ports_used, may_use
}
final class ArchitectureRules {
	static ArchRule inAComponent(List<ComponentRow> rows)             // R1
	static ArchRule onlyAllowed(ComponentRow row)                     // R2, one rule per row
	static ArchRule componentsFreeOfCycles()                          // R3
	static ArchRule noTestPortInMain()                                // R4
	static ArchRule useOnlyInAdapterAndShell()                        // R5
}
@AnalyzeClasses(packages = "org.tzi.use.tla", importOptions = ImportOption.DoNotIncludeTests.class)
final class ArchitectureTest       // the five rules over the main classes
final class ArchitectureCaseTest   // one test per fixture case below
```

| Rule | ArchUnit form | Fails when |
| --- | --- | --- |
| R1 | `classes().should().resideInAnyPackage(<the seven packages of the table>)` | a main class sits in a package that no row names, a subpackage of a component included |
| R2 | `classes().that().resideInAPackage(row.pkg()).should().onlyDependOnClassesThat(allowedFor(row))` | a class of the row depends on a class that the row does not allow |
| R3 | `slices().matching("org.tzi.use.tla.(*)..").should().beFreeOfCycles()` | two components depend on each other, directly or through a third |
| R4 | `noClasses().that(areNotTestPorts()).should().dependOnClassesThat(isTestPort())` | a main class other than a test port depends on `org.tzi.use.tla.read.ReadTestPort` or `org.tzi.use.tla.core.CoreTestPort`. Both predicates match a test port and its nested classes |
| R5 | `noClasses().that().resideOutsideOfPackages("org.tzi.use.tla.read", "org.tzi.use.tla.shell").should().dependOnClassesThat(resideInAPackage("org.tzi.use..").and(not(resideInAPackage("org.tzi.use.tla.."))))` | a class outside the USE adapter and the shell depends on a USE class |

R5 repeats part of R2 on purpose. An edit to a row of `components.tsv` cannot open USE to a third component.

Each rule calls `allowEmptyShould(true)`. A case imports one or two classes, so most rules match no class, and ArchUnit 1.3.0 fails such a rule by default (measured). javac copies a `static final` constant of a primitive or `String` type into the class that reads it, so no rule sees a dependency through such a constant (measured). Rule R6 checks the declaring side. Such a constant may only be declared in `org.tzi.use.tla.api`.

Each case below is one class in the fixture source set `plugins/TlaPlugin/src/test/fixtures/java`, compiled with the test classes and never packed in the plugin jar. `ImportOption.DoNotIncludeTests` keeps the fixtures out of `ArchitectureTest`. `ArchitectureCaseTest` imports the case's classes with `new ClassFileImporter().importClasses(...)`, runs the five rules, and asserts the failing rules and the class that the fixture depends on, or no violation. The fixture packages are relative to `org.tzi.use.tla`.

| Case | Fixture class | Fixture depends on | Expected |
| --- | --- | --- | --- |
| The real tree | every main class, through `ArchitectureTest` | as written | no violation |
| A port the table allows | `shell.ShellUsesPort` | `org.tzi.use.tla.read.ModelReader` | no violation |
| A public core type behind the port | `shell.ShellUsesProgram` | `org.tzi.use.tla.core.Program` | R2: shell, `Program` |
| A component that uses no port | `core.CoreUsesReader` | `org.tzi.use.tla.read.ModelReader` | R2: core, `ModelReader` |
| USE in the core | `core.CoreUsesUse` | `import org.tzi.use.uml.mm.MModel;` and a field of that type | R2 and R5: core, `MModel` |
| A fully qualified name | `core.CoreNamesUse` | the field `org.tzi.use.uml.mm.MModel m;`, with no import | R2 and R5: core, `MModel` |
| USE's model in the shell | `shell.ShellUsesSystem` | `org.tzi.use.uml.sys.MSystem` | R2: shell, `MSystem` |
| A test port in main code | `shell.ShellUsesTestPort` | `org.tzi.use.tla.core.CoreTestPort` | R2 and R4: shell, `CoreTestPort` |
| A test port in its own package | `core.CoreCallsTestPort` | `CoreTestPort.emit`, with no import | R4: core, `CoreTestPort` |
| A package that starts like an allowed one | `read.ReadUsesLookalike` | `org.tzi.use.umlx.Lookalike`, a fixture class | R2: read, `Lookalike` |
| A wildcard | `shell.ShellWildcard` | `import org.tzi.use.tla.core.*;` and a local of type `Program` | R2: shell, `Program` |
| A package with no component | `util.Stray` | nothing | R1: `Stray` |
| The port types use a component | `api.ApiUsesGenerator` | `org.tzi.use.tla.core.TlaGenerator` | R2: api, `TlaGenerator` |
| A cycle | `store.StoreUsesTlc` and `tlc.TlcUsesStore`, imported together | `TlcRunner` and `SpecWriter` | R3: store and tlc |

The module behind a port is `Program` and not `ExprLowering`. `ExprLowering` is package-private, so javac refuses the fixture before ArchUnit runs. The case therefore takes a class that is public for a test port. A wildcard import leaves nothing in the class file, so the wildcard case fails on the class that the code uses. The case "a qualified name in a comment" is gone, because a comment does not reach the class file.

### Code rules and their tools

Each tool runs in the gate and fails it on one finding.

| Tool | Runs on | Rule it enforces | What fails |
| --- | --- | --- | --- |
| ArchUnit 1.3.0 | the main classes and the fixture classes | R1 to R5 of the architecture test | `ArchitectureTest` or `ArchitectureCaseTest`, so the test build |
| javac `-Xlint:all -Werror` | `plugins/TlaPlugin/src/main/java` | no compiler warning, such as an unchecked conversion, a raw type, a fall-through `case` or a deprecated USE method | the main compile |
| Error Prone, the release that the scaffold unit pins, checked on Java 21 | `plugins/TlaPlugin/src/main/java`, as a javac plugin in the same compile | the checks that Error Prone enables by default. Under `-Werror` a check at level WARNING fails as one at level ERROR does | the main compile |
| ruff, the version that the scaffold unit pins | `ci/**/*.py`, 2 files today | ruff's default rule set | `ruff check ci` exits non-zero, so the gate step |
| shellcheck, the version that the scaffold unit pins | `ci/**/*.sh`, 18 files today | every shellcheck warning at its default severity | `shellcheck` exits non-zero, so the gate step |

The counts of CI scripts are from `git ls-files 'ci/**' | grep -cE '\.py$'` and the same with `\.sh$` (measured). The scaffold unit fixes each ruff and shellcheck finding in today's scripts, or disables that one finding with a comment that gives the reason, so the gate step starts green. No mutation testing tool runs. Each claim's broken variant is a typed `Mutation`, and the harness fails when the claim's predicate still holds on it, so each claim test is shown to fail on a wrong spec.

## Data types

The types that a port carries live in `org.tzi.use.tla.api`. That is every type of this section except `Source`, `ConstantValues` and `Valued`, which stay in the USE adapter, and `CheckedModel`, `Names`, `TlaIdent`, `Program`, `CheckPlan`, `Exploration` with its variants, `PropertyCheck` and `Prelude`, which stay in the core. The core's types are public only for `CoreTestPort`. Only the USE adapter depends on `org.tzi.use.uml..`, and rule R2 of the architecture test enforces it. No type that leaves the USE adapter holds a USE object.

### Outcome and refusal

```
sealed interface Outcome<T> permits Ok, Refused
record Ok<T>(T value)
record Refused<T>(NonEmptyList<Refusal> refusals, Optional<Slice> slice)   // the one-argument constructor leaves slice empty. Only Slicer sets it.
record Refusal(RefusalCode code, Site site, String message)
record Site(String element, Optional<SourcePos> pos) // element: "Buf::blockwait", "Lock::SomeoneCanMove"
record SourcePos(int line, int column)               // the plugin's own, copied from USE in the USE adapter
enum RefusalCode { ... }                            // one constant per row of inventory section 2 and per refused claim
```

A test asserts the code and the named element, then reads the message from the command's own output (inventory 4.10). Each code has one message template, kept next to the enum constant. `PluginError` is the one exception type. It means "the plugin broke its own contract". The entry point catches it, reports it through `Log.error`, calls `SpecWriter.clear`, and fails the run.

### Branded names

| Type | Holds | Made by |
| --- | --- | --- |
| `ClassRef` | a USE class name, checked to exist in the model | `SettingsParser`, `Lowering` |
| `OpRef` | a class and an operation name, checked to exist | `SettingsParser`, `Lowering` |
| `AttrRef` | a class and an attribute name | `Lowering` |
| `LabelRef` | an operation and a label name | `Lowering` |
| `LocalRef` | an operation and a local variable name | `Lowering` |
| `TlaIdent` | a TLA+ identifier that is not a reserved word and does not clash | `Naming` only, through a package-private constructor |
| `ModuleName` | a module name that is not a standard module's name | `ModuleName.of`, which refuses `MODULE_NAME_RESERVED`. `Naming` is its one production caller |
| `PoolSize` | an integer of at least 1 | `SettingsParser` |
| `FiniteDomain` | a non-empty finite set of values of one basic type | `SettingsParser` |

`SessionReader` returns a `Source`, the only type that holds a USE object. `Source` stays in the USE adapter.

```
record Source(MModel model, ConstantValues constants)
sealed interface ConstantValues permits NoConstants, Valued
record Valued(Map<String, Value> values)   // one entry per constant of the model, checked complete
```

### Settings

`SettingsParser` turns the `@tla(...)` annotations into typed settings. A setting is a request, and `CheckPlanner` decides whether the requests fit together.

```
record Settings(ModelSettings model, Map<ClassRef, ClassSettings> classes,
		Map<OpRef, OpRole> ops, Map<String, InvariantSettings> invariants,
		List<TemporalProperty> properties)
record ModelSettings(Optional<OpRef> init, InvariantScope invariants,
		Map<BasicType, FiniteDomain> domains, Map<BasicType, FiniteDomain> bounds,
		Optional<StateReduction> reduction)
record ClassSettings(PoolSize objects, boolean envCreates, boolean symmetry)
sealed interface OpRole permits Query, SettingsStep, ConcurrentCalls, ProcessBody, Helper
record Query()                                          // an OCL-defined operation with a result
record SettingsStep(Fairness fair, boolean angle, Map<String, FiniteDomain> params)
record ConcurrentCalls(int records, boolean reuse, Fairness fair, Map<String, FiniteDomain> params)
record ProcessBody(Fairness fair)                       // from MOperation.isProcess() and processFairness(), never an annotation
record Helper()                                         // called from a body, never a step of its own
enum Fairness { NONE, WEAK, STRONG }
enum At { EVERY_STATE, QUIESCENT }
record InvariantSettings(At at)
sealed interface TemporalProperty permits Always, Eventually, LeadsTo, InfinitelyOften
sealed interface StateReduction permits View, ActionConstraint, StateConstraint
```

An operation has exactly one `OpRole`, so the parser refuses an operation marked `process` in USE and `step="call"` in an annotation. `domain_T`, `bound_T`, `calls="N reuse"`, `param_x` and `at="quiescent"` appear in the handover models with no written meaning in the handover (read). The spec writer of the scaffold unit writes each key's meaning from `prototypes/use-to-tla/TLA-PROTOCOL.md`, as a table in the unit spec.

### The intermediate model

`Ir` states what the spec means, in terms that map one to one onto TLA+. It holds no USE object and no text. `CallStep.params` keeps the operation's declaration order.

```
record Ir.Model(String useName, List<Constant> constants, List<Assume> assumes,
		StateShape state, Body init, List<Action> actions,
		List<Process> processes, List<Procedure> procedures,
		List<Operator> queries, List<Invariant> invariants,
		Optional<Refinement> refinement)
record StateShape(List<Pool> pools, List<AttrVar> attrs, List<AssocVar> assocs)
record AttrVar(AttrRef attr, TypeTag type, Optional<Expr> init)   // init: the attribute's init: expression
record Constant(String name, TypeTag type)
record Assume(String name, Expr body)
sealed interface TypeTag permits IntT, BoolT, StrT, ObjT, SetT, BagT, SeqT, MapT, TupleT
```

The encoding follows inventory 1.4. A class is a pool of model values. An attribute is a function from the pool to values. An association is a set of tuples. OCL's undefined value is one model value, `Undef`. `Lowering` makes a `TypeTag` from each USE `Type` it reads. `Real`, an enum type, `OrderedSet` and every other type have no variant, so an attribute, a constant or an operand of such a type is refused (`REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE`). The one Real operand that passes is `pow` on two Integers directly under `floor()` or `round()`, which `StdOps` keys as one operation (a-11). `ObjT` stands for every class, because the allow-list refuses generalization. A `Create` statement and the `Init` state give each attribute its `AttrVar.init` value, or `Undef` when `init` is empty. USE evaluates the `init:` expression when it creates the object (read: `uml/sys/MObjectState.java`, as the round 2 check cites it).

Expressions form one sealed type. Each variant names a TLA+ meaning, not a USE class:

```
sealed interface Expr permits
	IntLit, BoolLit, StrLit, UndefLit, VarRead, AttrRead, NavRead, Let, IfThenElse,
	SetLit, SeqLit, BagLit, RecordLit, MapLit, BagMap, SetFilter, SeqFilter, Quant, Card,
	Arith, IntDiv, IntMod, Pow, Range, SetOp, SeqOp, Flatten, AnyOf, FirstMatch, Powerset,
	FunctionSet, MapGet, MapPut, MapKeys, SortBy, QueryCall, ConstRef, Compare, BoolOp
```

`IntDiv` and `IntMod` are separate variants, so the emitter cannot write `\div` or `%` for them (see "Integer division"). `AnyOf` carries the three-way meaning of inventory 1.18 on a Set or a Bag, and `FirstMatch` the first match on a Sequence. `BagMap` is `collect` over a Set, whose result is a Bag. `Powerset` and `FunctionSet` carry their size guards.

`ENABLED` is not an `Expr`. It lives in a second type that only an invariant holds:

```
sealed interface Formula permits Holds, Not, And, Or, Implies, ForAllObj, ExistsObj, EnabledOf
record Holds(Expr e)
record EnabledOf(Expr receiver, ProcessRef process)
record Invariant(String name, At at, List<LocalRef> vars, Formula body)   // vars: the context variables, each over every object of the class; self when the invariant names none
```

An action body takes `Expr`, so `oclIsEnabled()` in a step cannot be represented (refusal 2.20, claim b-62). The `u7-lock.use` invariants put `w.oclIsEnabled()` under `exists` and `and` (read).

Statements form a second sealed type. The type of a step fixes where an `await` can stand:

```
record Body(List<Step> steps, List<LocalRef> locals)   // a settings step, a procedure, the init operation; locals: the variables it declares, each Undef until a statement assigns it
record Step(LabelRef label, Optional<Expr> await, List<Stmt> stmts)   // the await opens the step or is absent
record ProcessStep(LabelRef label, Optional<Expr> await, List<ProcessStmt> stmts)   // a Process holds a List<ProcessStep>
sealed interface ProcessStmt permits Stmt, Either, With
record Either(List<Branch> branches)
record Branch(Optional<Expr> await, List<ProcessStmt> stmts)   // the await opens the branch or is absent
record With(LocalRef v, Expr range, Optional<Expr> await, List<ProcessStmt> stmts)   // range: a Set. The await opens the body or is absent
sealed interface Stmt extends ProcessStmt permits
	AssignAttr, AssignLocal, If, Goto, Assert, Skip, Create, Destroy,
	LinkInsert, LinkDelete, InlineCall, ProcCall, Fail
```

An `await` that does not open its step has no field (inventory 1.8, refusal 2.6). A labelled `while` lowers into steps and a `Goto`, so `Stmt` has no `While`, and an unlabelled `while` cannot reach the IR (b-16, b-39). `Either` and `With` stand only in a process step, never in a `Body` or an `If` branch (2.16 to 2.18). A `Branch` or a `With` body can hold another `Either` or `With`, as `u7-lock.use` line 37 puts a `with` in an `either` branch (read). `Lowering` refuses a `Goto` in a `Branch` or a `With` body (2.18). `Stmt` has no `for` loop and no nested block, because no claim proves either. `CheckedModel` wraps an `Ir.Model` and a `Names` table. Its constructor is package-private, `ModelAnalysis` is the only production caller, and `CoreTestPort.withModel` is the only other caller. `CheckPlanner` takes `CheckedModel`, so an IR that skipped the whole-model rules cannot be planned or emitted.

### Program and exploration

`Program` is everything the emitter writes from, and the typed value that the check seam mutates.

```
record Program(CheckedModel model, CheckPlan plan, Prelude prelude, Slice slice)   // slice: LoweredModel.slice, unchanged, for the header comment. A three-argument constructor passes a Slice with no entries, because existing tests construct a Program without one.
record CheckPlan(Map<ActionRef, Fairness> fairness, Exploration exploration)
sealed interface Exploration permits Safety, Liveness, Viewed
record Safety(List<InvariantRef> invariants, boolean checkDeadlock,
		Optional<StateConstraint> constraint, Optional<ActionConstraint> actionConstraint,
		Optional<Symmetry> symmetry)
record Liveness(List<InvariantRef> invariants, NonEmptyList<PropertyCheck> properties,
		boolean checkDeadlock)                      // no constraint, no action constraint, no symmetry
record Viewed(View view)                            // no invariant, no property, no deadlock check
sealed interface PropertyCheck permits Temporal, Refines
record Temporal(TemporalProperty property)
record Refines()                                    // PROPERTY Refines over Ir.Model.refinement
```

`Viewed` has no field for an invariant, a multiplicity check or deadlock checking (inventory 1.24, 2.23 and 2.24). The multiplicity checks are `InvariantRef`s. `Liveness` has no field for `CONSTRAINT`, `ACTION_CONSTRAINT` or `SYMMETRY`, each of which makes a liveness result unsound (trap 3.10, tlc.md rules 4, 8, 9 and 10). No claim checks that rule, and it costs no proved claim: b-25 and b-26 check no property, and b-27 and b-28 check invariants (read). The emitter writes `Ir.Model.refinement` as `Abs == INSTANCE ... WITH`. `PROPERTY Refines` comes only from a `Refines` in the plan, and only `Liveness` holds one, because the judge's `Refines == Abs!Spec` is temporal (read: `judges/b/u9c/LockedRight.tla`, line 5). `Prelude` maps a `PreludeOp` enum to the operator's definition, and production code always uses `Prelude.STANDARD`. Each guard's error text sits next to its enum constant:

| Operator | Meaning | Claims |
| --- | --- | --- |
| `Undef` | One model value, declared as a constant and set in the cfg. No other value equals it (inventory 1.4). | a-7, a-19 |
| `UseDiv(a, b)`, `UseMod(a, b)` | Division that truncates toward zero, and `Undef` for `b = 0`. See "Integer division". | a-4 |
| `MapGet(m, k)` | `IF k \in DOMAIN m THEN m[k] ELSE Undef`. | a-16 |
| `AnyOf(S, P)` | `Undef` with no match, the match with exactly one, and an `Assert` with several (1.18). | a-14 |
| `PowersetGuard(S)` | `SUBSET S`, or an `Assert` whose text names `powerset` and the limit 16 when `S` has more than 16 elements (1.22). | a-12, a-13 |
| `FunctionsGuard(S, T)` | `Undef` when `S` or `T` holds `Undef`. Otherwise `[S -> T]`, or an `Assert` whose text names `functions` and the limit 65536 when `S` is not empty and the count passes 65536 (1.21). The guard multiplies one factor at a time and stops past the limit, so it never computes `2^32`, which overflows (trap 3.9). | a-18, a-20 |

Every other `Undef` operand gives `Undef` through `ExprLowering`'s undefined rule. `TlcRunner` turns each guard's `Assert` text into `EvaluationError`, which names the limit.

### Generated spec and verdict

```
record GeneratedSpec(Module main, Optional<Module> atomic, String cfg, List<String> actions, Map<String, ElementRef> sources)   // atomic: present exactly when the plan holds Refines. actions: the TLA+ names that Next joins, in order, Terminating included, empty when Next is FALSE. A call step with a parameter is a step operator `C_op(self, p__a, ...)`: `actions` and `sources` name it `C_op`, and `Next`, fairness and `Angle` apply it over the pool and the domains. A Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}`; a setting narrows it to its values. sources: the model element of each action name, for each creation step, call step, call record set and process set, and, for each process set and call record set, its `_next` operator, its disjunction per record or object, and each of its step operators, mapped to the same element. A four-argument constructor without sources exists because existing tests call it.
record Module(ModuleName name, String tla)
sealed interface TlcVerdict permits
	NoError(long distinct, long initial, Optional<StateGraph> graph),   // TLC's distinct-state and initial-state counts, and the labelled graph of a -check run. The graph is an Optional because existing tests construct a NoError without one.
	InvariantViolated(String name, List<State> trace),
	PropertyViolated(List<String> names, List<State> trace),   // non-empty: TLC's plural line lists each name
	Deadlock(List<State> trace),
	AssumptionFalse(String name),
	EvaluationError(String message, List<State> trace)
```

`StateGraph(Map<StateId, State> states, Set<StateId> initial, Set<Edge> edges)` is the parsed state dump. `Edge(StateId from, StateId to, String action)` carries the TLA+ name of the action that labels it in TLC's `actionlabels` dump, without the arguments that TLC prints after the name. `StateGraph.edgesPerAction()` returns `Map<String, Long>`, the number of edges each action labels, and is the one place that counts them. `TlcRunOptions(boolean dumpGraph, int timeoutSeconds)` keeps the dump flag because existing tests pass it, and every `-check` run passes `true`, so every `-check` run writes the dump. A `State` maps each variable name that TLC prints to a value. `TlcRunner` cannot make a `TlaIdent`, which only `Naming` makes, so the harness reads each name through `Names`. The claims that compare state sets, values per state or successors per state read it: a-10, a-14, a-15, a-18, b-3, b-12 to b-14, b-19, b-38, b-43 to b-45, b-50 to b-52, b-55 and b-60. `TlcRunner` never returns `NoError` with 0 distinct states. It returns `VACUOUS_RUN` instead (refusal 2.27, trap 3.8).

### Slice and element status

`Slicer` gives every element of the model one status. The types make each illegal combination unrepresentable: a translated element has no reason, an omitted element has no code, and a removed element has a code or a removed element that it reads, never both.

```
sealed interface ElementRef permits TypeRef, ClassRef, AttrRef, AssocRef, OpRef, InvariantName, PostconditionRef, ConstantRef, InitStatementRef
record TypeRef(String name)                          // an enum, a data type or a signal declared by the model
record AssocRef(String name)
record InvariantName(ClassRef context, String name)  // a model invariant. The core's Safety.InvariantRef names a cfg invariant
record PostconditionRef(OpRef op, String name)
record ConstantRef(String name)
record InitStatementRef(OpRef init, int index)       // a top-level statement of the init operation, counted from 0
enum ElementKind { TYPE, CLASS, ATTRIBUTE, ASSOCIATION, OPERATION, INVARIANT, POSTCONDITION, CONSTANT, INIT_STATEMENT }   // ElementRef.kind(). OPERATION covers queries

sealed interface ElementStatus permits Translated, Omitted, Removed
record Translated()
record Omitted(OmitReason reason)
enum OmitReason { NOT_CHECKED, DEAD_DECLARATION, NOT_RUN }
sealed interface Removed extends ElementStatus permits RemovedByCode, RemovedByDependency
record RemovedByCode(NonEmptyList<Refusal> causes)  // every lowering refusal that names the element, in lowering order
record RemovedByDependency(ElementRef reads)         // "depends": the removed element that this one reads, writes or belongs to

record SliceEntry(ElementRef element, ElementStatus status)
record Slice(List<SliceEntry> entries, List<ElementRef> removedSteps)
	// entries: every element of the model once, in model order
	// removedSteps: each removed class, and each removed operation that USE can run or that owns a step, in model order. That is an operation in Draft.soilBodies, the operation of a CallStep, CallRecords or Processes action, and each procedure of a Processes action. Non-empty when the slice removed an action, a process or a procedure.
```

`Slice`'s compact constructor throws `PluginError` on an element listed twice, on `NOT_CHECKED` for a kind other than `INVARIANT`, on `DEAD_DECLARATION` for a kind other than `TYPE`, on `NOT_RUN` for a kind other than `OPERATION`, on a `RemovedByDependency` whose `reads` element has no `Removed` status in the same slice, and on a `removedSteps` element that has no `Removed` status. These are contracts of `Slicer`, not input checks. `Slice.whole()` is true when every status is `Translated`, so an `Omitted(NOT_RUN)` operation makes the slice not whole. `ClassRef`, `AttrRef` and `OpRef` keep their records and implement `ElementRef`. Each `ElementRef` prints as the verdict file names it: `Counter`, `Counter::r`, `Counter::boost`, `Counter::Pos`, `Counter::boost::post1`, `init#3`.

The elements of a model are the elements that USE's `info model` lists, plus each top-level statement of the init operation that the projection drops. A kept top-level init statement is part of the init operation and has no entry.

```
// org.tzi.use.tla.api, the types of the Slicer port
sealed interface LoweringRefusal permits OnElement, OnModel
record OnElement(ElementRef element, Refusal refusal)   // the element that holds the refused construct
record OnModel(Refusal refusal)                        // a refusal that names no element, such as an MModel accessor outside the allow-list
record Draft(Ir.Model model, Settings settings, List<ElementRef> elements, List<LoweringRefusal> refusals, Set<OpRef> soilBodies)
	// model: every element whose lowering raised no refusal. elements: every element of the model, in model order. soilBodies: every operation that is not a query, so each operation with a SOIL body or with no body, because USE runs both.
```

## Module contracts

### TlaCommand
- Input: the shell line after `tla` and the `IPluginShellCmd` that USE passes. Output: nothing returned. It calls the ports in the order that "Entry point" gives and hands the outcome to `Reporter`.
- Refuses: an unknown option, an option without its value, a second output folder or a missing one, with `TLA_USAGE`, the wrong word and the usage line. A `-tlc` path is made absolute here, because TLC runs in a working folder of its own. `-expect` without `-check`, or an `-expect` file that cannot be read or holds a line that is not `<kind> <element>`, with `TLA_USAGE` and the line. A `NoError` whose distinct-state count equals its initial-state count, with `ONLY_INITIAL_STATES`, because no step led out of the initial states and the invariants were checked on them alone. `TlcRunner` still returns that `NoError`, so a claim that expects a run with one state keeps its meaning. This rule comes before the partial pass, so a run whose kept actions all label no edge stays `ONLY_INITIAL_STATES`.
- Decides the outcome of a `Deadlock` or a `PropertyViolated` on a slice. When `slice.removedSteps()` is not empty, a `Deadlock` becomes the refusal `DEADLOCK_ON_SLICE`, and a `PropertyViolated`, a temporal property or `Refines`, becomes the refusal `PROPERTY_ON_SLICE`. Each refusal names the removed steps and exits 4. A removed step can leave a state with no successor, or take away the step that a fairness argument or the refinement needs, so neither verdict holds for the full model. An `InvariantViolated`, an `AssumptionFalse` and an `EvaluationError` stay as TLC gives them, because every state that TLC reaches on the slice is a state of the full model (n-8).
- Decides the outcome of every other `NoError` with one pure function, `RunScope.of(Slice slice, GeneratedSpec spec, StateGraph graph, Optional<ExpectedSlice> expected)`, which returns `RunScope(List<ElementRef> neverEnabled, List<ElementRef> unexpected, List<ElementRef> expectedButTranslated, VerdictOutcome outcome)`. A never-enabled element is the `sources` entry of an action whose element no edge label maps to through `sources`, by exact name. `Terminating` has no source and never counts. The outcome is `partial_pass` when the slice is not whole or `neverEnabled` is not empty, and `pass` otherwise. With `-expect`, `unexpected` lists each removed, omitted or never-enabled element that the file does not name, and the outcome is `pass` exactly when `unexpected` is empty. `expectedButTranslated` lists each entry of the file that matches a `Translated` and enabled element, or that matches no element of the slice. It is reported and never fails the run. `never_enabled` is decided per source element, so a step that TLC never reaches inside an element whose other steps label some edge is not reported (not fixed in U16).
- Parses `-expect <file>` at the boundary into `ExpectedSlice(Set<ExpectedEntry> entries)` with `record ExpectedEntry(ElementKind kind, String printed)`, one `<kind> <element>` per line, with `kind` and `element` as the verdict file's `slice` list writes them and blank lines ignored. An entry matches the slice element of the same kind whose printed form equals `printed`. The shell builds no `ClassRef`, `OpRef` or other branded name.
- Never: reads a file named after the model, reads `.use` text, or catches a refusal to continue. Owns: nothing.

### SessionReader
- Input: the USE `Session`. Output: `Outcome<Source>`.
- Refuses: no model loaded (`NO_MODEL`). A model with constants whose values the session does not hold (`CONSTANTS_UNSET`, claim b-7).
- Never: compiles text. The model is `session.system().model()`, and the constant values come from `MSystem.constantValue` (read: `MSystem.java`). Owns: every read of the USE session, `ModelReader.modelName` included.

### SettingsParser
- Input: `Source`. Output: `Outcome<Settings>`.
- Refuses: an unknown key, a value that does not parse, a name that does not resolve in the model, two roles on one operation, a role on the wrong kind of operation, fairness on a `step="new"` creation (2.25), and a settings step with a `Map` parameter (2.21).
- Reads the annotation `@tla` only. Refuses with `SETTING_NOT_READ` a `@tla()` with no key, an annotation whose name, in any case, starts with `tla` or differs from `tla` by one letter or one swap, and an annotation of any name that holds a key and a value that the plugin would accept on that element. The key may differ from the known one by one letter, one swap or its case, and for `domain_T`, `bound_T` and `param_x` only the prefix may differ. Lists every other annotation in `Settings.otherAnnotations`.
- Walks data types and signals with their members too. No key belongs there, so each one is `SETTING_WRONG_ELEMENT`.
- Never: reads a statement or an expression body. Owns: the typed `Settings`.

### Lowering

`Lowering` has three parts with one contract: `StateLowering` for the model's elements, `ExprLowering` for OCL expressions, and `BodyLowering` for SOIL bodies and their steps. It lowers bodies before invariants.

- Input: `Source` and `Settings`. Output: `Draft`, which `Slicer` turns into `Outcome<LoweredModel>`. A lowering refusal reaches the user only through `Slicer`.
- Records each refusal as an `OnElement` that names the class, attribute, association, operation, invariant, constant or model-level type that holds the refused construct, the operation for a construct in a body, a precondition, a parameter or a postcondition. An element with a refusal is absent from `Draft.model`. Every other element is lowered whole. A refusal that names no element is an `OnModel`.
- Raises, as `OnElement` or `OnModel` refusals: every model element and property outside the allow-list below. Every operation and query outside `StdOps`. A `Real` type anywhere (2.26, a-21), a Map comprehension (2.21), an output statement (b-15), an unlabelled `while` (b-16), an unlabelled `while` that holds an `await` (2.7, b-39), a `for` loop (`FOR_LOOP`, trap 3.20), a nested block (`NESTED_BLOCK`), which becomes `AWAIT_IN_NESTED_BLOCK` when the block holds an `await` (2.8, b-46), an `await` that does not open a process step (2.6, b-47), `either` or `with` outside a process step (2.16, 2.17, b-41), a label or `goto` inside an `either` branch or a `with` body (2.18), `with` over a non-Set, and `oclIsEnabled()` outside an invariant's `Formula` (2.20). Each invariant whose `EnabledOf` names a process with a refused step (2.20, b-62). The third form of 2.20, `oclIsEnabled()` on a class with subclasses, cannot reach `ExprLowering`, because generalization is refused.
- Never: uses `MStatementVisitor` or a default method of `ExpressionVisitor`. It dispatches with a Java `switch` over the concrete class and refuses the `default` branch with `UNKNOWN_STATEMENT` or `UNKNOWN_EXPRESSION`, naming the class. It never lowers an `ExpStdOp` or an `ExpQuery` by its class alone. Owns: the `Ir.Model`.

`MStatementVisitor`'s default methods skip `MAssertStatement`, `MAwaitStatement` and `MGotoStatement` with no error, and `MEitherStatement.processWithVisitor` and `MWithStatement.processWithVisitor` have empty bodies (read: `use-core/src/main/java/org/tzi/use/uml/sys/soil/`, kapp667/use4llm issue 53). `MStatement` is not sealed, so the `default` branch turns a statement class added to USE later into a refusal. `Lowering` keeps the set of process operations whose body it refused, and the invariant pass reads that set. Both halves of b-62 therefore come from one stage.

#### StdOps: operations and queries

`ExpStdOp` is one final class for every standard operation, with the operation in `opname()` (read: `uml/ocl/expr/ExpStdOp.java`). An `ExpQuery` subclass changes meaning with its range: `collect` gives a `Sequence` over a Sequence or an OrderedSet and a `Bag` over a Set or a Bag (read: `ExpCollect.java`, `ExpQuery.java`). `ExprLowering` therefore looks up both kinds in one table, `StdOps`, from `OpKey(String name, List<TypeTag> operands)` to an `Expr` variant and the claim that proves the row. An `ExpStdOp` keys on `opname()` and its operand types. An `ExpQuery` keys on its operation name, its range type and its body type. A key that has no row is refused with `UNKNOWN_OPERATION`, naming the operation and the types. Each unit adds the `ExpStdOp` rows that its claims' models use, each with its claim. The `ExpQuery` rows are these, and no other. The claim of each row is read from the claim's construct and the model line that uses the key (inferred where `core.use` serves several claims).

| Key | Lowers to | Claim |
| --- | --- | --- |
| `select(Set(Int), Bool)`, `select(Set(Set(Int)), Bool)` | `SetFilter` | a-2, a-10, a-11, a-12 |
| `select(Seq(Int), Bool)` | `SeqFilter` | a-6, a-9 |
| `reject(Set(Int), Bool)` | `SetFilter` on the negated body | a-2 |
| `collect(Set(Int), Int)` | `BagMap` | a-3 |
| `exists` and `forAll` over `Set(Int)` with a `Bool` body | `Quant` | a-2, a-14, a-15, b-3 to b-5 |
| `exists` and `forAll` over `Set(Set(Int))` or `Set(Map(Int, Str))` with a `Bool` body | `Quant` | a-12, a-18 |
| `forAll(Set(Tuple(first : Int, second : Int)), Bool)` | `Quant` | a-10 |
| `exists` and `forAll` over `Set(Obj)` with a `Bool` body | `Quant`, or `ExistsObj` and `ForAllObj` in a `Formula` | a-8, b-60 |
| `any(Seq(Int), Bool)` | `FirstMatch` | a-6 |
| `any(Set(Int), Bool)`, `any(Bag(Int), Bool)` | `AnyOf` | a-14 |
| `sortedBy(Seq(Int), Int)` | `SortBy` | a-9 |
| `sortedBy(Seq(Str), Str)` | refused, `SORT_STRING_KEY` | a-23 |

No row names `iterate`, `one`, `isUnique`, `collectNested` or `closure`, so each is refused. `floor(pow(Int, Int))` and `round(pow(Int, Int))` are `ExpStdOp` rows that lower to `Pow` (a-11). Any other `pow` is refused with `BARE_POW` (a-22). The rows were checked against every iterator in `handover/models/` with a grep for `->select`, `reject`, `collect`, `any`, `sortedBy`, `iterate`, `exists`, `forAll`, `one` and `isUnique` (measured).

#### The allow-list of model elements

`StateLowering` reads the model only through the accessors in this table, one row per element kind, and asks each element only the properties the row names. Any element kind or property that the table does not list is refused with `UNKNOWN_MODEL_ELEMENT`. A test lists `MModel`'s public accessors that return a collection or a map and fails when one is not in the table, so an element kind added to USE later cannot pass unread. Each refusal code has its own test.

| `MModel` accessor | Accepted form | Proved by | Refused, by code |
| --- | --- | --- | --- |
| `getImportedModels()` | Empty | every model | `IMPORTED_MODEL` |
| `dataTypes()` | Empty | every model | `DATA_TYPE` |
| `getSignals()` | Empty | every model | `SIGNAL` |
| `enumTypes()` | Empty | every model | `ENUM_TYPE` |
| `classes()`, `generalizationGraph()` | No generalization, not abstract, no protocol state machine | every model | `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE` |
| `MClassifier.attributes()` of each class | Not derived. Its type has a `TypeTag`. An `init:` expression, if present, lowers into `AttrVar.init` | a-5, a-6, a-8, a-10, a-11, a-15, b-12 | `DERIVED_ATTRIBUTE`, `REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE` |
| `associations()` | Binary, not an association class, and each end has a multiplicity, no qualifier, no `ordered`, no aggregation or composition, is not derived, and has no `union`, `subsets` or `redefines` | b-33 | `ASSOCIATION_CLASS`, `NARY_ASSOCIATION`, `QUALIFIER`, `ORDERED_END`, `AGGREGATION`, `DERIVED_END`, `END_CONSTRAINT` |
| `MClassifier.operations()` of each class | A query with an OCL body, or a SOIL body, with or without a precondition. A `process` operation | a-1, b-2, b-17 | `POSTCONDITION` |
| `classInvariants()` | Active, not negated, not existential | a-1 | `INACTIVE_INVARIANT`, `NEGATED_INVARIANT`, `EXISTENTIAL_INVARIANT` |
| `constants()` | Each type has a `TypeTag`. Lowers into `Ir.Model.constants` | b-3 to b-5 | `REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE` |
| `assumptions()` | Each body lowers through `ExprLowering` into `Ir.Model.assumes` | b-5 | the body's own code |
| `refinement()` | `null` becomes `Optional.empty()`. Each mapped expression lowers through `ExprLowering`, and `ModelAnalysis` checks the limits | b-8, b-9 | 2.12 to 2.15 in `ModelAnalysis` |

An inactive or negated invariant gives a spec that checks the opposite property, because USE skips or inverts it (read: `uml/sys/MSystemState.java`, as the round 2 check cites it). An imported model's elements are missing from `classes()` and `classInvariants()`, so a model with imports would lose them in silence. Check against the proved claims (measured). The 36 models that proved claims name were grepped for enum types, data types, signals, imports, abstract classes, generalization, association classes, `OrderedSet`, `Real`, derived elements, postconditions, aggregation, qualifiers and `ordered`. The only hits outside comments and the OCL operation `union` are the `Color` enum and the attribute `os : OrderedSet(Integer)` of `probe-soil.use`, which the b-12 to b-14 copy removes (see the check seam). 22 of the 36 models use `init:`, `probe-constants.use` uses constants and `assume`, and `u9c-locked.use` and `u9c-wrong.use` use `refines`. All of them are accepted rows.

### Slicer

`Slicer` decides the slice after `StateLowering`, from the `Draft` alone.

```
// org.tzi.use.tla.read.slice
public final class Slicer {
	public static Outcome<LoweredModel> slice(Draft draft, Set<RefusalCode> disabled)
}
final class References {                              // package-private, pure, an instance over the callee bodies
	References(Map<OpRef, Ir.Body> bodies, boolean transitive)   // transitive: a call adds the callee's references
	Refs of(Ir.Action a)                        // preconditions, parameter domains and body
	Refs of(Ir.Process p)                       // fairness, the steps, their awaits and Either and With branches
	Refs of(Ir.Procedure p)                     // the body and its frame locals
	Refs of(Ir.Invariant i)                     // the context class and the formula, EnabledOf included
	Refs of(Ir.Query q)
	Refs of(Ir.AttrVar a)                       // the owning class and the init: expression
	Refs of(Ir.AssocVar a)                      // the classes of both ends
	Refs of(TemporalProperty t)
	Refs of(StateReduction r)
	Refs of(Ir.Refinement m)                           // each mapped expression
	Refs of(Ir.Step s)                          // the await of an init step
	Refs of(Ir.Stmt s)                          // reads, for the init projection. InlineCall and ProcCall: the arguments and the callee's transitive reads
	Refs writes(Ir.Stmt s)                      // writes, for the init projection. InlineCall and ProcCall: the callee's transitive writes
}
record Refs(Set<TypeRef> types, Set<ClassRef> classes, Set<AttrRef> attrs, Set<AssocRef> assocs, Set<OpRef> ops, Set<String> locals)   // ops: called operations and queries, and the processes that EnabledOf names
```

- Input: `Draft`. Output: `Outcome<LoweredModel>`. Its `Ir.Model` and `Settings` hold the kept elements only, and its `Slice` lists every element of `Draft.elements`. An `EMPTY_SLICE` refusal carries in `slice` the `Slice` of every element of `Draft.elements`, with no `Omitted(NOT_RUN)`, because no kept element runs.
- Refuses: an `OnModel` refusal, or an `OnElement` refusal whose code has no row in the category table or whose element kind the row does not list. The refusal returns every lowering refusal, as a whole-model refusal did before U16 (rule 5). A temporal property, a state reduction or a refinement map whose `Refs` hold a removed element, with `SETTING_READS_REMOVED`, naming the setting and the removed element, because dropping a property or a reduction would change what the run checks in silence (rule 8). An empty slice, with `EMPTY_SLICE` and one of the three reasons below.
- Never: reads text or a USE object, drops a precondition, a guard or a statement of a kept element, keeps an element whose reference set holds a removed element, removes an element that no refusal and no reference reaches, or turns a code with no row into an omission. Owns: the `Slice`.

`References` switches over each sealed `Ir` type with no `default` branch, so a variant added to `Ir` fails the compile until it has its references.

#### The category table

Each row gives one code, or a group of codes that share every column, the element kinds that the code can name, the category of `docs/proof-chain/tla-plugin-block-refusal.md`, and the status of the named element. A construct of category 4 inside an element removes that element, so category 4 never reaches a status (rule 2). A code that is not in the table, or an element kind that its row does not list, refuses the whole model (rule 5).

| Code | Element it names | Category | Status of that element |
| --- | --- | --- | --- |
| `DATA_TYPE`, `SIGNAL` | type | 2 | `Omitted(DEAD_DECLARATION)` |
| `ENUM_TYPE` | type, attribute | 2 on a type. On an attribute, 4, an enum widened to a string, so 3 on the attribute | `Omitted(DEAD_DECLARATION)` on a type, `RemovedByCode` on an attribute |
| `POSTCONDITION` | operation | 3. USE fails and undoes a call whose postcondition is false, so a spec without the postcondition has more behaviors (category 4 on the operation). U17 checks postconditions on TLC's traces and may restore these operations | `RemovedByCode` on the operation. Its postconditions and its dependents follow through the walk |
| `INACTIVE_INVARIANT`, `NEGATED_INVARIANT`, `EXISTENTIAL_INVARIANT` | invariant | 1 | `Omitted(NOT_CHECKED)` |
| `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE` | class | 3 | `RemovedByCode` |
| `UNKNOWN_MODEL_ELEMENT` | class with no `objects` setting, operation whose parameter has no domain | 3 | `RemovedByCode` |
| `DERIVED_ATTRIBUTE`, `INIT_READS_STATE` | attribute | 3 | `RemovedByCode` |
| `REAL_TYPE` | attribute, operation, invariant | 3 on an attribute. In an expression, 4, so 3 on the element that holds it | `RemovedByCode` |
| `UNKNOWN_TYPE` | attribute | 3 | `RemovedByCode` |
| `ASSOCIATION_CLASS`, `NARY_ASSOCIATION`, `QUALIFIER`, `ORDERED_END`, `AGGREGATION`, `DERIVED_END`, `END_CONSTRAINT` | association | 3 | `RemovedByCode` |
| `ENABLED_OF_REFUSED_STEP` | invariant | 1 | `RemovedByCode` |
| `BARE_POW`, `SORT_STRING_KEY`, `UNKNOWN_OPERATION`, `UNKNOWN_EXPRESSION`, `ENABLED_OUTSIDE_INVARIANT` | operation, invariant, attribute (its `init:`) | 4, so 3 on the element that holds the expression | `RemovedByCode` |
| `FOR_LOOP`, `NESTED_BLOCK`, `AWAIT_IN_NESTED_BLOCK`, `AWAIT_NOT_FIRST`, `CHOICE_OUTSIDE_PROCESS`, `OUTPUT_STATEMENT`, `UNLABELLED_WHILE`, `UNLABELLED_WHILE_AWAIT`, `UNKNOWN_STATEMENT` | operation | 4, so 3 on the operation | `RemovedByCode` |
| `PROCEDURE_RESULT` | operation, the callee | 3 | `RemovedByCode` |

These codes have no row, so each refuses the whole model: `IMPORTED_MODEL`, because the imported elements are missing from `classes()` and cannot get a status. `SETTING_TWO_ROLES` and every other settings code, because a setting is a request that a slice would ignore. A code on a constant, because an `assume` reads it. Each code of `Source`, `SettingsParser`, `ModelAnalysis`, `Naming`, `CheckPlanner`, `SpecWriter`, `TlcRunner` and `TlaCommand`, because those stages run outside `Lowering` and never reach `Slicer`.

A removed invariant is category 1 in effect, fewer checks and the same behaviors. Its status stays `RemovedByCode` or `RemovedByDependency`, because the plugin could not translate it, and the verdict file names it as removed.

#### The walk

The walk computes the removed set `R` as a least fixpoint over the reference sets of `References`. It reads no text.

| Round | Adds to `R` | Status |
| --- | --- | --- |
| 0 | each element that a row with status `RemovedByCode` names | `RemovedByCode` |
| n + 1 | each element whose owner is in `R`: the attributes, operations and invariants of a removed class, the postconditions of a removed operation, and each association with an end on a removed class | `RemovedByDependency(owner)` |
| n + 1 | each kept action, process, procedure, invariant, query or attribute whose `Refs` hold an element of `R` | `RemovedByDependency(e)`, with `e` the first element of `R` in its `Refs`, in the order classes, attributes, associations, operations, each sorted by name |

The walk stops at the first round that adds nothing. `R` grows and the model is finite, so the walk ends, and `R` does not depend on the order of the elements. A model-level type read by a kept element is a `PluginError`, because the element that reads it was refused with `ENUM_TYPE` or `UNKNOWN_TYPE`. An element with an `Omitted` row and a `Removed` status from another refusal or the walk is `Removed`. After the walk, the slicer checks the temporal properties, the state reduction and the refinement map, and refuses with `SETTING_READS_REMOVED` when one of their `Refs` holds an element of `R`. An operation outside `R` with a SOIL body is `Omitted(NOT_RUN)` when no kept element reaches it. The roots are each operation whose `OpRole` is `SettingsStep`, `ConcurrentCalls` or `ProcessBody`, the init operation, and every kept invariant, query, temporal property, state reduction, refinement map and `assume`. An operation is reached when it is a root or sits in the `Refs.ops` of a reached element, to a fixpoint. A `NOT_RUN` operation stays out of `Next` as before, and the slice is not whole, so the run is a partial pass that `-expect` can name. An unreached query has no effect on a state and stays `Translated`. After that, every element not in `R` and with no `Omitted` status is `Translated`. The `Settings` of the output drops each entry whose element is in `R`.

#### The init projection and `EMPTY_SLICE`

The init operation that `ModelSettings.init` names is projected after the walk. A top-level statement is a `Stmt` of the init body's step list, not one inside an `If` branch.

| Top-level statement | Result |
| --- | --- |
| `References.writes` is not empty and every element in it is in `R`, or is a local that only dropped statements assign | dropped, with `InitStatementRef` and `RemovedByDependency(first written element)` |
| any other statement whose `References.of` or `References.writes` holds an element of `R` or a local that only dropped statements assign | `EMPTY_SLICE`, reason `INIT_USES_REMOVED`, naming the statement and the element |
| any other statement | kept unchanged |

The writes and reads of an `InlineCall` or a `ProcCall` are those of the callee, transitively, so a call to a setup operation that writes kept and removed state empties the slice. A `Step.await` of the init body whose `References.of` holds an element of `R` empties the slice with `INIT_USES_REMOVED`, naming the step's label. `InitStatementRef.index` is the index of the `Ir` statement among the top-level `Stmt`s of `Ir.Model.init`, counted from 0 across its steps in order. It is not the index of the USE statement, because a labelled `while` lowers into several steps and a `Goto`.

`EMPTY_SLICE` is a `RefusalCode` with exit 4, as every refusal but `TLC_TIMEOUT`. Its argument is one `EmptySliceReason`:

```
enum EmptySliceReason { INIT_USES_REMOVED, INIT_OPERATION_REMOVED, NO_CLASS }
```

| Reason | When | Site |
| --- | --- | --- |
| `INIT_USES_REMOVED` | a kept top-level init statement reads or writes removed state, or an init step's `await` reads it | the init operation, and the statement's index and the removed element in the message |
| `INIT_OPERATION_REMOVED` | the init operation is in `R` | the init operation |
| `NO_CLASS` | the kept model has no pool, the case of a model with no class and no refusal included | `-` |

A refused run leaves no `.tla` or `.cfg` file, as every refusal does. Rule 2 of `tla-plugin-block-refusal.md` names `VACUOUS_RUN` for an empty init. `EMPTY_SLICE` replaces it there, because the slicer refuses before TLC runs. `Slicer` refuses a model with no class before the core, so the core never sees one. The `PluginError` "a model without a pooled class lands in U3" in `CheckPlanner` stays as a contract check that no input reaches.

### ModelAnalysis
- Input: `Ir.Model` and `Settings`. Output: `Outcome<CheckedModel>`.
- Refuses: every rule that needs the whole model or the call graph. That is a creation of a process instance reachable from any settings step, any process operation or the `init` operation (2.1, 2.2, b-53), a process class with no `init` operation (2.3, b-54), a contract on a process operation (2.4), a name clash (2.5, raised by `Naming`), recursion, a procedure with a result type and a tail call that ends a procedure (2.9, b-57, b-58), a call that can bind to several operations (2.10), a break of PlusCal labelling rule 18 or 19 on any branch (2.11), and the refinement limits (2.12 to 2.15, b-11).
- Never: changes the IR. Owns: the call graph.

The call graph starts from each settings step, each process body and the `init` operation, and follows every chain with no name skipped (inventory 1.10 and 4.3). A refusal names the operation that holds the construct, not the step that reached it (plugins#202). A test reaches each refused construct through a chain of calls, through the `init` operation, and through a helper operation.

### Naming
- Input: the `Ir.Model`, once per run, after the other rules of `ModelAnalysis` pass, with its `useName` and the name of every class, attribute, operation, local, label and constant. Output: `Outcome<Names>`. `Names` maps every IR element to one `TlaIdent`, and holds the `ModuleName` of the main module and, when the model has a refinement map, of the atomic module.
- Refuses: two elements that map to one identifier (`NAME_CLASH`, 2.5), naming both. A TLA+ reserved word, or a name the emitter writes for this model, such as `Init`, `Next`, `Spec`, `vars`, a prelude operator, or `pc` and `stack` when the model has a process or a procedure (`NAME_RESERVED`). The set comes from the `Ir.Model`, so the attribute `pc` of `map.use` (a-15) and `funset.use` (a-18) stays legal. A module name of a standard module, such as `Integers`, `Naturals`, `Sequences`, `FiniteSets` or `TLC` (`MODULE_NAME_RESERVED`).
- Never: renames an element to dodge a clash. Owns: `Names`, which `CheckedModel` carries to the emitter and the harness.

### CheckPlanner
- Input: `CheckedModel` and `Settings`. Output: `Outcome<Program>`, with `Prelude.STANDARD`.
- Refuses: a requested reduction that `Exploration` cannot hold, which covers 2.23, 2.24 and a reduction next to a temporal property or a refinement map (`REDUCTION_WITH_PROPERTY`, trap 3.10). A `View` on a model with an invariant or an association (`VIEW_WITH_CHECK`, 2.23), naming the check, because every association adds a multiplicity check.
- Never: drops a check. Every invariant of the sliced `Ir.Model`, every multiplicity check and, when `Ir.Model.refinement` is present, a `Refines` is in the plan, or the plan is refused. A check of a removed element is absent from its input, and `Slice` names it. Owns: the choice of what TLC checks.

Deadlock checking is on by default (trap 3.7), so a `View` needs it turned off in the annotations. A model with processes gets the stuttering step that is enabled when every process is done (1.11).

### Emitter
- Input: `Program`. Output: `GeneratedSpec`. It is a total function and never refuses. Each action name maps to its model element through `GeneratedSpec.sources`, so a never-enabled action maps to an element without a second naming table.
- Never: decides scope. A case it cannot write means an earlier stage broke its contract, so it throws `PluginError`. Owns: the text.

The emitter writes TLA+ directly, with the state encoding that PlusCal would give: a `pc` function per process set, a `stack` per process for procedures, and one frame variable per procedure local (inventory 1.12). It fully parenthesizes every compound subexpression and never writes a bulleted `/\` or `\/` list, which rules out tla.md rules 10 and 13 (trap 3.15). It writes `EXTENDS Integers, Sequences, FiniteSets, TLC` in every module (trap 3.14), `Map` literals and `put` as `:>` and `@@`, never `EXCEPT` (1.20), and the `Prelude` operators into each module. If U12 encodes the bags of a-11 with the standard `Bags` module, the `EXTENDS` line adds `Bags`, and `Naming` reserves `Bags` as a module name and the operator names it defines. The first line of every generated file is a header comment that names the plugin, the USE model and a digest of the whole `GeneratedSpec`. The lines after it in the same comment list each removed element of `Program.slice` with its code or `depends` element, and each omitted element with its reason, in the format of the slice line of `Reporter`, or `none`.

### SpecWriter
- Input: `GeneratedSpec` and an output directory, or, for `clear`, the USE model's name and the output directory. Output: `Outcome<SpecFiles>`, or, for `clear`, the deleted files.
- Refuses: an output directory that cannot be written (`OUTPUT_UNWRITABLE`), and a file it would write that exists without the generated header (`OUTPUT_NOT_GENERATED`).
- Never: overwrites or deletes a file without the generated header. Owns: the files in the output directory.

`SpecWriter` writes only when every earlier stage returned `Ok`. It first deletes every file whose header names the same USE model, then writes each module and the cfg to a temporary name and renames it. Each rename is atomic, and the set is not, so `TlcRunner` refuses files with two digests, or a body that does not match the digest of its header (`OUTPUT_MIXED`). On a refusal or a `PluginError`, `TlaCommand` calls `SpecWriter.clear`, which deletes every file whose header names the USE model, the atomic module included. `clear` needs no `ModuleName`, so it works when the run stopped before `Naming`. `Reporter` prints one line per deleted file. Claim b-7 checks that no `.tla` or `.cfg` file exists after a refusal.

`SpecWriter.deleteVerdict` removes a stale `tla-verdict.json` when a run starts, and `writeVerdict` writes the run's own through a temporary file and an atomic move. The verdict file has no generated header, so `clear` never deletes it. When the folder cannot be written, `writeVerdict` refuses with `OUTPUT_UNWRITABLE` and the run writes no verdict file. `writeVerdict` writes the slice fields of `RunVerdict` as "Outcomes and the verdict file" gives them, and decides nothing. "Outcomes and the verdict file" gives its fields.

### TlcRunner
- Input: the `SpecFiles` that `SpecWriter` wrote, the pinned jar path, and a run option set (the timeout). Output: `Outcome<TlcVerdict>`. Every `NoError` holds the labelled `StateGraph`.
- Refuses: a missing jar or a jar whose sha256 differs from the pinned one (1.25, `TLC_JAR_MISMATCH`), a run past its bound (`-timeout`, 600 seconds by default), a TLC message that is not in its table of known messages (`TLC_OUTPUT_UNKNOWN`), a TLC warning (`TLC_WARNING`), files with two digests (`OUTPUT_MIXED`), and a run with 0 distinct states (`VACUOUS_RUN`). A SANY error on a generated spec is a plugin bug, so it raises `PluginError` with SANY's text. The runner reads TLC's output on another thread and waits for the process with the bound. On expiry it destroys the process and its descendants.
- Never: reads a verdict from the exit code alone, passes `-deadlock` on its own initiative, skips a line of TLC's output, or returns an `Edge` with no action label. A dump line it cannot parse is `TLC_OUTPUT_UNKNOWN`. Owns: the TLC process and its working folder.

It runs with `-workers 1`, so the trace and the state count are stable (trap 3.13), and with `-tool`, so it classifies every message by TLC's message code. TLC writes `states/` and the dump into a fresh working folder that the runner creates with `-metadir` and deletes after the run. The flags are measured on the pinned jar. The runner passes `-workers 1`, `-tool`, `-metadir <dir>` and `-dump dot,actionlabels <file>` on every run, and never `-deadlock`, which switches deadlock checking off. It starts the JVM with `-XX:+UseParallelGC`, because TLC prints warning 2401 without it. The dump costs at most the 35% that U14 measured for TLC's coverage on the largest spec of the perf checks. Above that, the runner counts edges from TLC's coverage instead, and `decisions.tsv` records why.

### Reporter
- Input: any `Outcome`. Output: lines on USE's console. Each refusal goes through `Log.error(line, 4)`, or `Log.error(line, 5)` for `TLC_TIMEOUT`. Each `TlcVerdict` other than `NoError` goes through `Log.error(line, status)` with the status of its outcome. A `partial_pass` goes through `Log.error(line, 3)`, with a line that names each element of `unexpected`, or of the whole slice and `neverEnabled` without `-expect`. A `generated_partial` goes through `Log.error(line, 3)`, with a line that names each removed and omitted element. Each element of `expectedButTranslated` gets one plain console line, never through `Log.error`, so it sets no status and a `-q` run does not exit 2 for it. A `PluginError` goes through `Log.error(line)`, with no status, so a `-q` run exits 2 as it does for any USE error. A `-q` run drops everything that USE writes, so `Reporter` turns USE's quiet mode off for each error line and back on after it. The error lines are the only output of a `-q` run. A `-q` run exits 0 only on a written spec or `NoError` (trap 3.17). The `PROPERTY_VIOLATED` line joins the violated names with `, ` (#206).
- Slice line: every `Ok` of `ModelReader.read` prints one plain line, with or without `-check` and whatever a later stage returns, `tla: slice removed=<element(code|depends element),...> omitted=<element(not_checked|dead_declaration|not_run),...>`, with `none` for an empty list, from `LoweredModel.slice`.
- Annotations line: an `Ok` of `ModelReader.read` on a model with annotations of other tools prints `tla: other annotations @<name> on <element>,...`.
- Scope line: a `NoError` prints one line before any refusal of the shell, `tla: scope actions=<names> invariants=<names> properties=<names> never_enabled=<elements> distinct_states=<n> initial_states=<n>`, with `none` for an empty list. The action names come from the `Next` line of the generated module, the invariants and properties from the cfg, `never_enabled` from `RunScope`, and the counts from TLC. The operations that no action runs are the `not_run` entries of the slice line.
- Never: prints a refusal as a warning, a success line next to a refusal other than the scope line, or a partial pass with status 0 unless `RunScope` gave `pass`. Owns: the console.

## Boundaries

Four components touch something outside the plugin, and each guards its own: the shell guards USE's shell line and console, the USE adapter guards USE's model and session, the spec store guards the output directory, and the model checker guards the TLC process and its jar. The core and the port types touch nothing outside the JVM's memory. A refusal reaches the user by one path: a stage returns `Refused`, `TlaCommand` stops before `SpecWriter` writes, `SpecWriter.clear` removes the earlier spec, and `Reporter` writes each refusal through `Log.error`. USE prints an evaluation exception in an `init` or `derive` expression as nothing and stores undefined (trap 3.19, fork#29). The plugin reads the model, not the state, so it cannot see that. The fork fixes it through use-mode's three roles.

## The source of truth for the model

The plugin reads `session.system().model()` and nothing else. It never opens the `.use` file and never compiles a model of its own, which closes class 4.8 and plugins#201, #207 and #191. A `refines atomic` map over two lines is one `Expression` in `MModel.refinement()`, so its layout cannot leak. `MModel.refinement()` returns `null` with no refinement and an empty map for `refines atomic` with no `map` line (read: `MModel.java`). The initial state comes from the `init` operation that `@tla(init="C::op")` names. `BodyLowering` lowers it into `Ir.Model.init`, and the emitter writes it as `Init` from the empty state. A settings step that calls the `init` operation uses the same lowering.

## Entry point

One shell command, `tla`, with two forms:

```
tla <outDir>                write <Model>.tla and <Model>.cfg into <outDir>
tla -check <outDir>         write both, run TLC on them, and print the verdict
tla -check -expect <file> <outDir>   as -check, and accept the slice that <file> names
```

`-tlc <jar>` names the TLC jar. There is no default jar: `-check` without `-tlc` refuses with `TLC_JAR_MISMATCH`, whose site says that no jar was given. `-timeout <seconds>` (an integer of at least 1) bounds the TLC run, 600 by default, and a run past the bound ends with `TLC_TIMEOUT` (status 5, #209). A CI job sets the bound with `tla -check -timeout <seconds>`. The command translates model constants (plugins#190). It has no GUI action, which would be a second entry point with no exit code. `TlaCommand` calls the ports in this order:

```
ModelReader.read(session) -> TlaGenerator.generate -> SpecWriter.write -> TlcRunner.check   (check only with -check)
on a refusal or a throwable: SpecWriter.clear(ModelReader.modelName(session), outDir)
every outcome -> Reporter
every run that names an output folder -> SpecWriter.writeVerdict (after SpecWriter.deleteVerdict at the start of the run)
```

### Outcomes and the verdict file

The self-model holds the table, and the build generates `org.tzi.use.tla.api.VerdictOutcome` from it. A run without `-q` keeps exit 0. The statuses are the plugin's own, and `exit_status` in the verdict file repeats them. The status of the `-q` process covers the whole script: it is 2 when any other command reported an error with no status, such as a `constants` command that a false `assume` refuses, whatever the plugin reported.

| `outcome` in the verdict file | `-q` status | When |
| --- | --- | --- |
| `pass` | 0 | TLC found no error, the distinct states exceed the initial states, and `RunScope` gave `pass`: the slice is whole and every action labels an edge, or `-expect` names every element that would make the run a partial pass |
| `generated` | 0 | `tla` without `-check` wrote the spec of a whole slice and did not call TLC |
| `generated_partial` | 3 | `tla` without `-check` wrote the spec of a slice that is not whole and did not call TLC |
| none | 1 | USE's final `check` failed and nothing else was reported |
| `internal_error` | 2 | Any throwable out of a port, a `PluginError` or not (`INTERNAL_ERROR`), or an error with no status |
| `partial_pass` | 3 | TLC found no error, the distinct states exceed the initial states, and the slice is not whole or an action labels no edge of TLC's graph, unless `-expect` names every removed, omitted and never-enabled element |
| `refused` | 4 | Any refusal but `TLC_TIMEOUT`, `ONLY_INITIAL_STATES`, `EMPTY_SLICE`, `SETTING_READS_REMOVED`, `DEADLOCK_ON_SLICE` and `PROPERTY_ON_SLICE` included |
| `timeout` | 5 | `TLC_TIMEOUT` |
| `assumption_false` | 10 | `AssumptionFalse`. A guard: USE's `constants` command checks the same assumptions first and keeps no value when one is false, so no shell script reaches it. Claim b-5 reaches it through `ReadTestPort` |
| `deadlock` | 11 | `Deadlock` on a slice with no removed step |
| `invariant_violated` | 12 | `InvariantViolated` |
| `property_violated` | 13 | `PropertyViolated` on a slice with no removed step |
| `evaluation_error` | 14 | `EvaluationError` |

The statuses 10 to 14 are TLC's own exit statuses. A status that two outcomes share would hide one of them. Statuses 0 and 3 are the exceptions. Only a run with `-check` gives `pass` or `partial_pass`, and only a run without it gives `generated` or `generated_partial`. The plugin's own 5 differs from the 124 of GNU `timeout`.

The verdict file is `tla-verdict.json` in the output folder of `tla`. It is one JSON object on one line with a trailing newline, and its keys come in this order.

- `schema`: 1.
- `model`: the USE model's name, or `null` when no model is loaded.
- `outcome` and `exit_status`: the row of the table.
- A run with TLC's "no error" adds `distinct_states`, `initial_states` and `actions`, the names that `Next` joins. `ONLY_INITIAL_STATES` has these counts and `refusals` as well.
- Every run whose `ModelReader.read` returned `Ok`, or refused with a `Slice`, adds `slice`, with or without `-check`. A run that reaches TLC adds `never_enabled`. `slice` lists every element of the model once, in model order, as an object with `kind`, `element` and `status` (`translated`, `omitted` or `removed`). An omitted element adds `reason` (`not_checked`, `dead_declaration` or `not_run`). A removed element adds `code` and `message`, the code and the text of its first cause, or `depends`, the element it reads. `never_enabled` lists the never-enabled elements.
- A model with annotations of other tools adds `other_annotations`, a list of `@<name> on <element>`, when `ModelReader.read` returned `Ok`. A reader of a `-q` run finds there an annotation that was meant for the plugin and that no refusal caught.
- A run with `-expect` adds `unexpected` and `expected_translated`.
- `RunVerdict` carries these fields as `Optional<Slice> slice` and the three lists of `RunScope`.
- A violation adds `violated`, the list of names that TLC prints (`PropertyViolated` carries a list), and `steps`.
- An evaluation error adds `message`.
- An internal error adds `message`, the throwable's class and message as `Throwable.toString()` gives them.
- A refusal or a timeout adds `refusals`, a list of objects with `code`, `site` and `message`.

The file is deleted when the command starts and written last, so a reader never sees the file of an earlier run. It is no generated spec, so a refused run still leaves no `.tla` or `.cfg` file. A usage error deletes `tla-verdict.json` in every word of the line that may name a folder, and writes none. The error line on stderr gives the reason. An unwritable folder cannot hold the file, so the exit status alone gives the outcome in that case.

`Source.of(Optional<MModel>, ConstantValues, Set<RefusalCode>)` in the USE adapter returns `Outcome<Source>` and raises `NO_MODEL` and `CONSTANTS_UNSET` itself. `SessionReader` calls it with the session's values, and `ReadTestPort.read` with the harness's values. No production port takes a hook. The claim harness enters through the two test ports (see "The check seam").

## The check seam

U1 builds a differential harness, `ClaimHarness`, in `plugins/TlaPlugin/src/test/`, in package `org.tzi.use.tla.harness`. It reaches the plugin through the shell command, the production ports and the test ports `ReadTestPort` and `CoreTestPort`, and through no package-private member. It runs each claim of `claims-a.tsv` and `claims-b.tsv` on the real tools.

1. **Parse the claims.** `ClaimParser` reads the two TSV files into `Claim` records, and gives each claim the `unit` and the typed `predicate` of its `coverage.tsv` row. A row is live when its unit has closed, and pending otherwise. The harness skips and counts a pending row. The `predicate` column becomes one variant of a sealed `ClaimPredicate`: `VerdictEquals`, `DistinctStatesEqual(n)`, `ReachableValuesEqual(projection)`, `InitialStateEqual`, `ValuesPerStateEqual(query)`, `TraceLengthEqual(n)`, `Refused(code, element)` or `Removed(code, element)`. `Removed` holds when the run writes a spec and the verdict file lists the element as `removed` with that code. A predicate the parser cannot place fails the harness.
2. **Run USE.** The harness runs the claim's scenario in the real USE build, `java -jar use-gui.jar -nogui -q`, with a timeout (trap 3.21). It fails on any error line in the output, not on the exit code alone (trap 3.17), and it counts an `N/A` invariant as a failure (trap 3.18).
3. **Run the plugin.** The harness runs the claim, and later its mutant, in process: `ReadTestPort.read`, `CoreTestPort.plan`, `CoreTestPort.emit`, `SpecWriter.write` and `TlcRunner.check`. The scenario's last command in step 2 is `tla -check <dir>`. The harness fails when the digest in that run's generated header differs from the digest of the in-process run (kapp667/use4llm-plugins#241, M6). A refused claim reads the refusal from the console output of the step 2 run (class 4.10).
4. **Run the judge.** The harness runs TLC on the claim's judge and cfg from `handover/judges/` with the pinned jar and one worker.
5. **Compare.** The predicate compares the plugin's `TlcVerdict` with the judge's verdict and with USE's output. Projections use `Names`, which the harness gets from `CoreTestPort.plan`.
6. **Run the broken variant.** Each claim's `broken_variant` is a typed `Mutation` in the test source set, never a patch on generated text (U6 finding 3). The harness runs the same predicate on the mutant and fails when the predicate still holds (class 4.7).

```
sealed interface Mutation permits ProgramChange, DisableRule
record ProgramChange(UnaryOperator<Program> change)   // a proved claim: applied between CoreTestPort.plan and CoreTestPort.emit
record DisableRule(RefusalCode code)                  // a refused claim: in the disabled set of ReadTestPort.read and CoreTestPort.plan
```

A `ProgramChange` edits the IR, the plan or the prelude. A change to the IR builds its `Program` with `CoreTestPort.withModel`. For a-4 it makes `Range(3, 1)` non-empty. For a-16 it replaces `MapGet`'s prelude operator with a bare function application. For b-25 it replaces `Viewed` with a `Safety` that has no view. Under a `DisableRule`, the stage that owns the code accepts the construct and lowers it as the broken variant states, most often as `Skip`, and the harness writes the spec with `SpecWriter`. The predicate must then fail. For b-7 a spec file exists afterwards, and for b-15 and b-46 the verdict file lists `op_print` or `Buf::blockwait` as translated, not removed (inventory 4.7).

The coverage table below becomes `plugins/TlaPlugin/src/test/resources/coverage.tsv` in the scaffold unit, which is then its one copy. Each row has a `unit` column and a typed `predicate` column. The coverage test fails when the ids differ from the ids of `claims-a.tsv` and `claims-b.tsv`, when a live row has no `Mutation`, and, from U13, on any pending row. Claim b-5 sets `N = 0`, which USE's `constants` command refuses (read: claim b-5). The harness calls `ReadTestPort.read` with those values, then `TlaGenerator.generate`, `SpecWriter.write` and `TlcRunner.check`, and compares TLC's `AssumptionFalse(Positive)` with USE's refusal of the same values. It is the one claim with no shell run to compare. Claims b-25 and b-26 run TLC with a `VIEW` and an `ACTION_CONSTRAINT`, but `s5-s5.use` carries no annotation for either (read). The scaffold spec writer adds the two annotation keys and a model copy that uses them.

Claims b-12 to b-14 share `models/b/probe-soil.use` with the refused b-15 and b-16, and a refusal writes no spec. Their harness cases therefore run on a copy of the model without the refused operations and the `for` loops. The copy also drops the `Color` enum with its attribute `col`, and the attribute `os : OrderedSet(Integer)`, because the allow-list refuses both types and no claim proves either. Dropping `col` and `os` narrows b-12's "every other attribute and link keeps its value" to the attributes the copy keeps. The copy and both narrowings are one oracle gap with the claim files, tracked by kapp667/use4llm-plugins#239. The unit that lands b-12 logs it in `p2p/tla-plugin/decisions.tsv` with the oracle, the file, the line and the ambition "nothing wrong in silence". A claim with judge `use` compares the plugin's verdict with USE's check output only. A claim with judge `none: a check of TLC against itself` (b-27, b-28) compares two plugin runs.

## Coverage

A refused claim names the module that refuses it. A removed claim names the module that raises the code and `Slicer`, which removes the element. "Prelude" is the `Prelude.STANDARD` that the emitter writes. Every proved claim also passes through `Emitter` and `TlcRunner`, which the table lists only where they carry the meaning.

| Claim | Status | Answered by | Note |
| --- | --- | --- | --- |
| a-1 | proved | ExprLowering | Nested if keeps the first arm whose guard holds |
| a-2 | proved | ExprLowering | |
| a-3 | proved | ExprLowering | `BagMap`, then `asSet` |
| a-4 | proved | ExprLowering, Prelude | `IntDiv` and `IntMod` through `UseDiv` and `UseMod` |
| a-5 | proved | ExprLowering | |
| a-6 | proved | ExprLowering | `FirstMatch`: `any` on a Sequence picks the first match |
| a-7 | proved | ExprLowering, Prelude | `Undef` |
| a-8 | proved | StateLowering, BodyLowering | Attributes as functions, `RECURSIVE` query operators |
| a-9 | proved | ExprLowering | |
| a-10 | proved | ExprLowering | |
| a-11 | proved | ExprLowering | |
| a-12 | proved | ExprLowering, Prelude | `Powerset` |
| a-13 | refused | Prelude, TlcRunner | Guard stops TLC above 16 elements, and the runner reports `EvaluationError` |
| a-14 | proved | ExprLowering, BodyLowering, Prelude | `AnyOf`, and `Either` and `With` in a process step |
| a-15 | proved | ExprLowering | `MapLit`, `MapPut` as `:>` and `@@` |
| a-16 | proved | ExprLowering, Prelude | `MapGet` on a missing key is `Undef` |
| a-17 | refused | USE parser, SessionReader | USE refuses the model, and `tla` refuses with `NO_MODEL` |
| a-18 | proved | ExprLowering, Prelude | `FunctionSet` |
| a-19 | proved | ExprLowering, Prelude | Undefined element gives `Undef` |
| a-20 | refused | Prelude, TlcRunner | Guard stops TLC past 65536 maps |
| a-21 | removed | StateLowering, ExprLowering, Slicer | `Removed(REAL_TYPE, C::r)` |
| a-22 | removed | ExprLowering, Slicer | `Removed(BARE_POW, <element>)` |
| a-23 | removed | ExprLowering, Slicer | `Removed(SORT_STRING_KEY, <element>)` |
| b-1 | proved | Emitter | Module and `EXTENDS` |
| b-2 | proved | ExprLowering, Emitter | Query operations as operators |
| b-3 | proved | SessionReader, StateLowering, Emitter | `CONSTANTS` and their cfg values |
| b-4 | proved | CheckPlanner | `INVARIANT` |
| b-5 | proved | StateLowering, Emitter, TlcRunner | `ASSUME`, `AssumptionFalse` |
| b-7 | refused | SessionReader | `CONSTANTS_UNSET` |
| b-8 | proved | StateLowering, ModelAnalysis, Emitter, CheckPlanner | `INSTANCE ... WITH` and `PROPERTY Refines` |
| b-9 | proved | Emitter, CheckPlanner | Empty map |
| b-11 | refused | ModelAnalysis | `REFINES_NON_PROCESS_STEP` (2.13) |
| b-12 | proved | BodyLowering | Runs on a copy of `probe-soil.use` without the refused operations, `col` and `os` (kapp667/use4llm-plugins#239) |
| b-13 | proved | BodyLowering | As b-12 |
| b-14 | proved | BodyLowering | As b-12 |
| b-15 | removed | BodyLowering, Slicer | `Removed(OUTPUT_STATEMENT, op_print)`. The spec has no action for `op_print` |
| b-16 | removed | BodyLowering, Slicer | `Removed(UNLABELLED_WHILE, <operation>)` |
| b-17 | proved | SettingsParser, CheckPlanner | `ProcessBody(NONE)` |
| b-18 | proved | SettingsParser, CheckPlanner | `ProcessBody(WEAK)` |
| b-19 | proved | BodyLowering, CheckPlanner | `ConcurrentCalls`, leads-to |
| b-20 | proved | BodyLowering | |
| b-21 | proved | CheckPlanner | `<<A>>_v` from `angle` |
| b-22 | proved | CheckPlanner | |
| b-23 | proved | CheckPlanner | Deadlock checking |
| b-24 | proved | CheckPlanner, Emitter | Terminating stutter (1.11) |
| b-25 | proved | CheckPlanner | `Viewed` |
| b-26 | proved | CheckPlanner | `Safety` with an action constraint |
| b-27 | proved | CheckPlanner | `Safety` with a state constraint from `bound_T` |
| b-28 | proved | CheckPlanner | `Safety` with symmetry |
| b-29 | proved | ExprLowering, CheckPlanner | Clock attribute and invariant |
| b-30 | proved | CheckPlanner | `Liveness`: always, eventually, leads-to |
| b-32 | proved | CheckPlanner | |
| b-33 | proved | BodyLowering, Emitter | `Init` from the `init` operation |
| b-34 | proved | BodyLowering | `Assert` |
| b-36 | proved | BodyLowering | Undefined assertion fails the call |
| b-38 | proved | BodyLowering | Jump to the opening label |
| b-39 | removed | BodyLowering, Slicer | `Removed(UNLABELLED_WHILE_AWAIT, <operation>)` |
| b-41 | removed | BodyLowering, Slicer | `Removed(CHOICE_OUTSIDE_PROCESS, <operation>)` |
| b-43 | proved | BodyLowering | `await` in a labelled `while` |
| b-44 | proved | BodyLowering | `await` in an `if` branch |
| b-45 | proved | BodyLowering | Holding `await` adds no step boundary (1.7) |
| b-46 | removed | BodyLowering, Slicer | `Removed(AWAIT_IN_NESTED_BLOCK, Buf::blockwait)` |
| b-47 | removed | BodyLowering, Slicer | `Removed(AWAIT_NOT_FIRST, <operation>)` |
| b-48 | proved | BodyLowering | |
| b-50 | proved | BodyLowering | |
| b-51 | proved | BodyLowering | |
| b-52 | proved | BodyLowering | |
| b-53 | refused | ModelAnalysis | `LATE_PROCESS_CREATION` |
| b-54 | refused | ModelAnalysis | `PROCESS_WITHOUT_INIT` |
| b-55 | proved | BodyLowering, ModelAnalysis | Procedures and their stacks |
| b-57 | refused | ModelAnalysis | `RECURSIVE_PROCEDURE` |
| b-58 | refused | ModelAnalysis | `PROCEDURE_RESULT` |
| b-60 | proved | ExprLowering, Emitter | `Formula.EnabledOf` |
| b-62 | removed | Lowering, Slicer | `Removed(ENABLED_OUTSIDE_INVARIANT, <step>)`, and `Removed(ENABLED_OF_REFUSED_STEP, <invariant>)` on each of the 3 invariants |

The table has 23 rows from `claims-a.tsv` and 51 from `claims-b.tsv`, 74 in all. Recount with `awk -F'\t' 'FNR>1' claims-a.tsv claims-b.tsv | wc -l` in `p2p/tla-plugin/handover/`.

## Two open questions

### An await inside a nested block: refuse

The plugin refuses an `await` inside a nested `begin ... end` block with `AWAIT_IN_NESTED_BLOCK`, naming the operation. Log row 86 of `prototypes/use-to-tla/tla-protocol-log.tsv` has the decision "translated await at any depth of one body", and its reason cell says "an await inside a nested block is refused" (read). The row's runs cover two forms only: an `await` in a labelled `while` (13 states) and an `await` in an `if` branch (6 states). No judge covers a nested block. The verdict, inventory row 2.8 and claim b-46 all state the refusal, and decision 1.3 keeps every unproven construct a refusal. The decision cell is wider than its evidence. A nested block can declare locals, as `u8-block.use` does with `declare u`. A step boundary inside the block would need that local to live across steps as a frame variable, an encoding no judge checks (inferred). A later unit can lift the refusal with a judge that crosses a block local over an `await`.

### Integer division: translate with USE's meaning

The plugin translates `div` and `mod` with two prelude operators that truncate toward zero, as USE does, and never writes `\div` or `%` for them.

```
UseDiv(a, b) == IF b = 0 THEN Undef
		ELSE LET q == (IF a >= 0 THEN a ELSE -a) \div (IF b > 0 THEN b ELSE -b)
		     IN IF (a >= 0) = (b > 0) THEN q ELSE -q
UseMod(a, b) == IF b = 0 THEN Undef ELSE a - b * UseDiv(a, b)
```

Both return `Undef` when either operand is `Undef`, through the emitter's undefined rule.

USE computes `div` as Java's `i1 / i2` and `mod` as `i1 % i2` (read: `Op_integer_idiv` and `Op_integer_mod` in `StandardOperationsNumber.java`). Java truncates toward zero, so `-7 div 2 = -3` and `-7 mod 2 = -1`. A divisor of 0 throws `ArithmeticException`, which `ExpStdOp.eval` turns into undefined (read), and the spec gives the same `Undef`. TLA+'s `\div` rounds toward negative infinity and `%` is in `0..b-1` (tla.md rule 11). By hand, `UseDiv(-7, 2) = -3`, `UseMod(-7, 2) = -1`, `UseDiv(7, -2) = -3` and `UseMod(7, -2) = 1`, as Java gives (inferred, not run). Claim a-4 checks only `7 div 2 = 3` and `7.mod(2) = 1` (read: `core.use`, invariant `arith`). The unit that lands `IntDiv` and `IntMod` therefore lands a new judged claim in the same PR: USE and TLC evaluate `a div b` and `a mod b` for every `a` in `-20..20` and every `b` in `-5..5`, 0 included. Its `ProgramChange` replaces `UseDiv` and `UseMod` with plain `\div` and `%`, and must fail at `(-7, 2)`. Refusing `div` and `mod` would drop the proved a-4, and the sign of an operand is known only when the spec runs. **The 32-bit boundary.** USE's `Integer` is a Java `int` that wraps with no error (kapp667/use4llm issue 54). `Integer.MIN_VALUE div -1` gives `Integer.MIN_VALUE` in Java (read, not measured). TLC stops with an explicit error at its own bound, such as "Overflow when computing 2^32" (inventory 3.9). The plugin adds no bound check. `TlcRunner` parses TLC's overflow message into `EvaluationError`, so a run that reaches the bound never ends as `NoError`. Where USE wraps, the spec's side is an explicit error. The fork fixes the wrap under issue 54.

## Unit list

`p2p/tla-plugin/plan.md` cuts the build into 13 units and gives each unit its claims, files and checks. `python3 p2p/tla-plugin/plan-check.py` checks where each claim sits. This list gives what each unit builds. The units land in this order.

1. **U1 Scaffold.** All six packages with their ports. Shell: `TlaCommand`, `Reporter`. Port types: `Outcome`, `Refusal`, `LoweredModel`, `SpecFiles` and the others the ports name. USE adapter: `ModelReader`, `ReadTestPort`, `SessionReader`, `SettingsParser` with every key, and an empty `Lowering` that refuses everything with `UNKNOWN_*`. Core: `TlaGenerator` and `CoreTestPort`, whose stages throw `PluginError` until U3. Spec store: `SpecWriter`. Model checker: `TlcRunner`. Tests: `ClaimHarness`, `ArchitectureTest` and `ArchitectureCaseTest` with `components.tsv` and the fixture classes, and the coverage test. Build: `-Xlint:all -Werror` and Error Prone on the main compile, with the Error Prone release pinned and checked on Java 21. CI: ruff on `ci/**/*.py` and shellcheck on `ci/**/*.sh`, at pinned versions, with today's findings fixed. This unit checks the USE package names of `components.tsv` on the USE jars.
2. **U2 Self-model.** `plugins/TlaPlugin/model/`, the generators of `components.tsv`, the ArchUnit rule parameters, `RefusalCode.java` and `port-signatures.tsv`, the drift check, and `ModelConformanceTest`. Until U11, the self-model's formal check runs USE's `check` and the ModelValidator only. No skill or brief runs the prototype translator on the self-model.
3. **U3 Settings steps.** USE adapter: `StateLowering` with the whole allow-list, `BodyLowering` for unlabelled bodies, and `ExprLowering` with the undefined rule. Core: `ModelAnalysis`, `Naming`, `CheckPlanner` with `Safety`, `Emitter` and `Prelude.Undef`.
4. **U4 Fairness and liveness.** Core: `CheckPlanner` with `Liveness` and the fairness map, and `Emitter` for `WF`, `SF`, `<<A>>_v` and `PROPERTY`. Model checker: `TlcRunner` for `PropertyViolated`.
5. **U5 Labelled bodies and await.** USE adapter: step cutting in `BodyLowering` for labels, `goto`, labelled `while` and `await`, and concurrent calls. Core: a program counter per call record in `Emitter`.
6. **U6 Processes.** USE adapter: `ProcessBody` and `ProcessStep`. Core: the terminating stutter, the call-graph rules 2.1 to 2.4 of `ModelAnalysis`, and process fairness.
7. **U7 Choice.** USE adapter: `Either` and `With` in process steps, nested as `u7-lock.use` nests them. Core: `Prelude.AnyOf` with its several-match `Assert`.
8. **U8 Procedures.** USE adapter and core: `ProcCall`, `InlineCall`, stacks and frames, and the rules 2.9 to 2.11 of `ModelAnalysis`.
9. **U9 Refinement.** USE adapter: `refinement()` in `StateLowering`. Core: the limits 2.12 to 2.15 in `ModelAnalysis`, `Refines` in `CheckPlanner`, and `INSTANCE ... WITH` and the atomic module in `Emitter`. Spec store: the atomic module in `SpecWriter`.
10. **U10 ENABLED.** Port types: `Formula` and `EnabledOf`. USE adapter: the b-62 rules of `Lowering`. Core: `ENABLED` in `Emitter`.
11. **U11 Scalar and set expressions.** USE adapter: the `StdOps` rows of `core.use` and `probe-query.use`, and queries as operators. Core: `IntDiv` and `IntMod` with `UseDiv` and `UseMod`. The plugin generates the self-model's spec, and TLC checks that spec from this unit on.
12. **U12 Collections and limits.** USE adapter: the `StdOps` rows of sequences, records, bags, maps and function sets. Core: the `Prelude` guards `PowersetGuard`, `FunctionsGuard` and `MapGet`.
13. **U13 State reductions.** Core: `CheckPlanner` with `Viewed` and the reductions of `Safety`, for the settings `bound_T` and `symmetry`, the view and the action constraint.

U7 translates `either` and `with`. Refusing them would refuse the proved claims a-14 and b-60, which use them in process steps. U7 lands claim n-2, which compares the full states of USE, TLC and a PlusCal judge, program counters included.

## Rationale

### Alternatives considered

- **Translate in one visitor from the metamodel to text.** Rejected. It mixes scope decisions, analysis and printing, the call-graph rules of 2.1 and 2.10 would need a second pass anyway, and `MStatementVisitor` drops `either`, `with`, `assert`, `await` and `goto` in silence.
- **Emit PlusCal and run `pcal.trans`.** Rejected. A failed step is undone and counts as disabled (inventory 1.5, 1.13 and 1.19), which TLA+ writes as the guard of one action and PlusCal cannot undo. A holding `await` adds no boundary (1.7), and `either` is a union of results inside a sequence (1.17). The labelling rules 18 and 19 stay refusals, because USE checks them at run time only (1.14).
- **Refuse the whole model on any refusal.** Replaced at U16 by `Slicer`. The objection to a partial spec was that a spec without one step is a warning followed by a result. It falls, because the scope line and status 3 state the slice before any result, and `-expect` makes a CI job name the slice it accepts. A refused model still leaves no file, so claim b-7 holds. The b-12 to b-14 copy of `probe-soil.use` and the oracle gap of kapp667/use4llm-plugins#239 stay until a unit moves those claims onto a slice.
- **Decide the slice inside `StateLowering`.** Rejected. `StateLowering` sees each element once, before the elements that read it, so it needs the same walk afterwards for the 513 dependents that the corpus measured.
- **Decide the slice in the core.** Rejected. Refusals would cross the read-to-core port, and the core would hold USE adapter facts.
- **A slice as a variant of `Refused`.** Rejected. `Refused` means "never a partial value". A slice is an `Ok` whose `Slice` gives every element its status.
- **Direct removal only, with no walk.** Rejected. 7 corpus rows then end with `TLC_OUTPUT_UNKNOWN`, because their specs name removed variables.
- **The expected slice as a model setting.** Rejected. The corpus removes 383 classes and 1,333 elements, and a file keeps the model free of plugin bookkeeping.
- **Throw refusals as exceptions.** Rejected. The first refusal would hide the others, and b-62 expects four errors from one model. An exception also blurs "the plugin refuses this model" and "the plugin has a bug".
- **Add a GUI action, or put the plugin in use-core.** Rejected. A GUI action has no exit code, and no claim needs it. The plugin needs no change to USE.
- **Key `ExpQuery` in a second table next to `StdOps`.** Rejected. Two tables would hold one decision, "which typed operation does a claim prove", in two places.
- **List refused model features only.** Rejected. A list of refusals is open, so an element kind it forgets passes unread, as `init:`, data types and imports did in round 2.
- **Lowering in the core, behind a copy of USE's model.** Rejected. See "Why `Lowering` stays in the USE adapter".
- **Java interfaces for `SpecWriter` and `TlcRunner`.** Rejected. Neither has a second implementation. `Reporter` is tested on `Outcome` values, and `TlcRunner`'s message table on TLC's text, so no test needs a stub of either port.
- **`check` on `TlaGenerator`, as before.** Rejected. The core would use the spec store and the model checker. With the shell ordering the ports, the core imports nothing but `java` and the port types.
- **A hand-written scanner of qualified names in the source.** Rejected. It missed a call to `CoreTestPort` or `ReadTestPort` from the same package, which needs no import, and its prefix match took `org.tzi.use.umlx` for `org.tzi.use.uml`. It also needed its own parser for comments and string literals. ArchUnit reads the class files and has neither hole.
- **A mutation testing tool.** Rejected. Each claim's broken variant already shows that its test can fail.
- **A hook on a production port, as `generate(Source, Hooks)` was.** Rejected. A production call could then skip a rule or edit a `Program`. The test ports carry both, and the architecture test keeps them out of main code.
- **The harness in the core's package, on package-private stages.** Rejected. The harness needs both the USE adapter and the core, and a class sits in one package.
- **The port types inside the core.** Rejected. The spec store and the model checker would then use the core for `Outcome` and `GeneratedSpec`, and the core's public types would mix its input with its internal `Program`.
- **The base design.** Candidate 3 of three, with grafts from candidates 1 and 2. The evidence files under `p2p/tla-plugin/evidence/` record the candidates and the blind checks.

### Which principle changed which choice

- **redesign-from-first-principles.** `Lowering` returns a `Draft` and never refuses by itself, so `Slicer` is the one stage that decides between a slice and a whole-model refusal. The process declaration is read from `MOperation.isProcess()`, not from an annotation. The allow-list became one row per `MModel` accessor with a closing rule and a reflection test, instead of more refused features added to an open list.
- **foundational-thinking.** The `Ir` comes before any component. The emitter and the harness share one naming table, `Names`.
- **model-the-domain.** The category table decides what each refusal code does to its element, in one place, and a code with no row refuses the model. `OpRole` replaced a set of flags on an operation. `Step` with an optional opening `await` replaced a rule checked in several places. `Exploration` replaced three refusal checks in the planner.
- **type-system-discipline.** `ElementStatus` is sealed, so a removed element cannot hold both a code and a dependency, and an omitted one cannot hold a code. `EmptySliceReason` gives `EMPTY_SLICE` three reasons and no other. `Formula` keeps `ENABLED` out of action bodies. `CheckedModel` keeps an unanalysed IR from the planner. `TlaIdent` puts the clash check in `Naming`. `IntDiv` keeps `\div` out of the output. `Viewed` cannot hold an invariant. `TypeTag` has no `OrderedSet` or `Real` variant, so such a value cannot enter the IR. `BagMap`, `SeqFilter` and `FirstMatch` give each range kind its own meaning.
- **boundary-discipline.** `TlaCommand` parses the `-expect` file into `ExpectedSlice` at the shell line, and `RunScope.of` is a pure function over typed values. `Slicer` reads `Ir` only. The USE adapter is the only importer of `org.tzi.use.uml`, and it parses USE's model into `Ir`. The core is pure and touches nothing outside memory. The architecture test enforces every edge of the component table. `null` from `MModel.refinement()` becomes `Optional` at the boundary. The `switch` with a refusing `default` makes an unknown USE class an explicit error.
- **laziness-protocol.** `ExpQuery` rows sit in `StdOps`, the one table of proved operations. The `ExpQuery` table lists only the keys the models use. The round 1 log and the candidate synthesis left this document for the evidence files. ArchUnit, javac, Error Prone, ruff and shellcheck replace the hand-written scanner, so the test keeps only `components.tsv` and five rules.
- **minimize-reader-load.** One writer to the console, one writer to disk, and one package that reads USE. A port is a facade class, and a component with one module offers that module. No interface has a single implementation. A reader who asks "where does this refusal come from?" finds one `RefusalCode` and one component.
