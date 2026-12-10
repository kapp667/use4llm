# U2 Self-model: spec

Goal: the production TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. Its own design is a USE model, `TlaPlugin/model/tla-plugin.use`, and the plugin's structure is generated from it: `components.tsv`, the ArchUnit rule parameters, `RefusalCode.java` with each message template, and `port-signatures.tsv`. The gate fails when a committed generated file differs from the regenerated one, when the model breaks one of its own invariants, and when a compiled port differs from the generated signature table.

Labels: **measured** (run on the fork's USE of `TLA+` and the U1 plugin at 16941ddd), **read** (file and line), **inferred**.

## 0. Correction to the plan

`p2p/tla-plugin/plan.md`, U2, line "Unit" asks for "one case per edge of the model's TLC state graph and reports 100 percent edge coverage". This contradicts the plan's own decision table (row "The self-model uses only constructs lowered by U11") and "Questions settled by `decide.md`", item 2: no TLC run on the self-model exists before U11, because only the plugin may generate its spec. That decision holds. In U2, `ModelConformanceTest` is structural:

- a reflection test that compares the compiled ports with the generated `port-signatures.tsv`;
- the architecture tests, fed by the generated `components.tsv` and `arch-rules.tsv`.

The per-edge conformance cases and their coverage move to U11. The plan's U2 "Unit" line becomes: "`gate.sh` passes with `live=2`. `ModelConformanceTest` passes, and the drift step prints `gate: drift ok`."

## 1. The model

File `TlaPlugin/model/tla-plugin.use`. The measured copy is `evidence/tla-plugin.use`; it is the model to commit, byte for byte. Allowed constructs only (plan, U2): classes, attributes of type `Integer`, `Boolean`, `String`, `Set(String)`, binary associations, the `init` operation, settings steps with unlabelled bodies, and OCL of rows a-1, a-2, a-5, a-8. No enum, generalization, `Real`, `OrderedSet`, label or `if` in a body.

Settings: `@tla(init="Plugin::build", invariants="every-state")` on the model; `@tla(objects="N")` on each class; `@tla(step="call")` on each operation of `Run`.

### Classes

| Class | `objects` | Attributes | Role |
| --- | --- | --- | --- |
| `Plugin` | 1 | none | holds `build()`, the `init` operation |
| `Component` | 6 | `name : String`, `pkg : String`, `mayUse : Set(String)`, `holdsConstants : Boolean` | one row of `components.tsv`. `mayUse` is the `may_use` column. `holdsConstants` marks the one package where a `static final` constant may be declared (R6) |
| `Port` | 7 | `name : String` (full class name), `test : Boolean` | a port class. `test` marks a test port (R4) |
| `Method` | 11 | `name : String`, `isStatic : Boolean`, `returns : String`, `params : String` | one public method of a port. `returns` and `params` are `java.lang.reflect.Type.getTypeName()` text; `params` joins the parameter types with `,` and no space |
| `Refusal` | 38 | `name : String`, `template : String` | one constant of `RefusalCode` with its message template |
| `Run` | 1 | `stage : String`, `loaded`, `constantsSet`, `writable`, `generates`, `files`, `reported : Boolean`, `exitCode : Integer` | one `tla` command run, for the refusal semantics |

### Associations

| Association | Ends | Meaning |
| --- | --- | --- |
| `Offers` | `Component [1] role owner`, `Port [*] role offered` | the component a port belongs to |
| `Uses` | `Component [*] role user`, `Port [*] role used` | the `ports_used` column |
| `Declares` | `Port [1] role port`, `Method [*] role methods` | the methods of a port |

### Object diagram that `build()` makes (measured)

| Component | `pkg` | `mayUse` | `holdsConstants` | offers | uses |
| --- | --- | --- | --- | --- | --- |
| shell | `org.tzi.use.tla.shell` | `org.tzi.use.runtime..`, `org.tzi.use.main..`, `org.tzi.use.util.Log` | false | `TlaCommand` | `ModelReader`, `TlaGenerator`, `SpecWriter`, `TlcRunner` |
| read | `org.tzi.use.tla.read` | `org.tzi.use.uml..`, `org.tzi.use.main..` | false | `ModelReader`, `ReadTestPort` (test) | none |
| core | `org.tzi.use.tla.core` | empty | false | `TlaGenerator`, `CoreTestPort` (test) | none |
| store | `org.tzi.use.tla.store` | empty | false | `SpecWriter` | none |
| tlc | `org.tzi.use.tla.tlc` | empty | false | `TlcRunner` | none |
| api | `org.tzi.use.tla.api` | empty | true | none | none |

The 11 methods are the rows of `port-signatures.tsv` in section 2. The 38 refusals are the 38 constants of U1's `RefusalCode.java` with their templates unchanged (measured: 38 constants, read from `RefusalCode.java` lines 9 to 46).

### Invariants: R1 to R6 and the run

| Name | OCL | Rule |
| --- | --- | --- |
| `Component::R1_OnePackageEach` | `Component.allInstances()->forAll(c \| c <> self implies (c.pkg <> self.pkg and c.name <> self.name))` | R1: one package per component. Each port is in exactly one component by `Offers`' multiplicity `[1]` |
| `Component::R2_OnlyShellUsesPorts` | `self.used->notEmpty() implies self.name = 'shell'` | R2: only the shell uses another component's port |
| `Component::R2_NoOwnPort` | `self.used->forAll(p \| p.owner <> self)` | R2 |
| `Component::R3_NoCycle` | `self.used->forAll(p \| p.owner.used->forAll(q \| q.owner <> self))` | R3, to depth 2. With R2 only the shell uses ports, so no longer cycle can exist |
| `Component::R4_NoTestPortUsed` | `self.used->forAll(p \| not p.test)` | R4 |
| `Component::R5_UseOnlyInAdapterAndShell` | `self.mayUse->notEmpty() implies (self.name = 'read' or self.name = 'shell')` | R5 |
| `Component::R6_OneConstantsHome` | `Component.allInstances()->select(c \| c.holdsConstants)->size() = 1 and (self.holdsConstants implies self.offered->isEmpty())` | R6 |
| `Refusal::UniqueCode` | `Refusal.allInstances()->forAll(r \| r <> self implies r.name <> self.name)` | one constant per code |
| `Method::UniqueMethod` | `self.port.methods->forAll(m \| m <> self implies (m.name <> self.name or m.params <> self.params))` | no duplicate signature |
| `Run::RefusedLeavesNoSpec` | `self.stage = 'refused' implies (not self.files and self.reported and self.exitCode = 2)` | never wrong in silence |
| `Run::DoneHasSpec` | `self.stage = 'done' implies (self.files and not self.reported and self.exitCode = 0)` | never wrong in silence |

R5 trusts that every `mayUse` entry is a USE package or class. All six entries are (read: shape, "Components and ports"). No allowed string operation checks the prefix; see "Open questions".

### Refusal semantics as settings steps (`Run`)

The pipeline of the shape's "Entry point": read, generate, write; on any refusal, clear the spec, report through `Log.error`, exit 2. `-check` is out of this slice (see "Gaps").

| Step | Parameters | Precondition | Effect |
| --- | --- | --- | --- |
| `start` | `loaded`, `constantsSet`, `writable`, `generates : Boolean` | `stage` is `idle`, `done` or `refused` | copies the four inputs, `reported := false`, `stage := 'start'`. `files` keeps its value: a spec of an earlier run may exist |
| `readOk` | none | `stage = 'start' and loaded and constantsSet` | `stage := 'read'` |
| `generateOk` | none | `stage = 'read' and generates` | `stage := 'generated'` |
| `writeOk` | none | `stage = 'generated' and writable` | `files := true`, `exitCode := 0`, `stage := 'done'` |
| `refuse` | none | `(stage = 'start' and not (loaded and constantsSet)) or (stage = 'read' and not generates) or (stage = 'generated' and not writable)` | `files := false`, `reported := true`, `exitCode := 2`, `stage := 'refused'` |

`init` leaves `Run` at `stage = 'idle'`, every Boolean false, `exitCode = 0`.

### USE transcript (measured)

`java -jar use-gui.jar -nogui -nr tla-plugin.use init.cmd`, where `init.cmd` is `!create p : Plugin`, `!p.build()`, `check`, three size queries. Exit 0. Excerpt of `evidence/init-transcript.txt`:

```
init.cmd> check
checking invariant (1) `Component::R1_OnePackageEach': OK.
...
checking invariant (11) `Run::RefusedLeavesNoSpec': OK.
checked 11 invariants in 0.026s, 0 failures.
-> 6 : Integer     (Component)
-> 38 : Integer    (Refusal)
-> 11 : Integer    (Method)
```

No line holds `N/A` in any transcript of `evidence/` (measured: `grep -c N/A` is 0 for each).

## 2. The generators

One generator, `org.tzi.use.tla.model.SelfModelGenerator`, Java, in the test source set (`TlaPlugin/src/test/java/org/tzi/use/tla/model/`). Each output is a pure function of the object diagram after `init`.

Language: Java, compiled by `gate.sh` step 3. Reasons: the reflection side of the signature check and `RefusalCode.java` are Java, so the generator and `ModelConformanceTest` share one notion of a type name (`Type.getTypeName()`); it reuses the test support that drives the USE shell (`support/UseShell`, `Env`); a Python script would need ruff extended beyond `ci/**/*.py`. It lives in the test source set so that R1 never sees a seventh package and it never enters the plugin jar.

### How it reads the model

```
SelfModelGenerator <USE home> <model dir> <out dir>
```

1. Runs `java -jar <USE home>/lib/use-gui.jar -H=<USE home> -nogui -nr <model dir>/tla-plugin.use <model dir>/generate.cmd`, with a 120 s timeout. `-q` is not passed: under `-q` USE prints no answer to `?` (measured).
2. `TlaPlugin/model/generate.cmd` is committed; its measured copy is `evidence/generate.cmd`. It runs `!create p : Plugin`, `!p.build()`, `check`, then four `?` queries, one per table. Each query returns one `String`, the whole TSV text, built with `sortedBy` and `iterate`. USE prints `\t` and `\n` of a string literal as a raw tab and newline, and `'` inside a string as a raw `'` (measured).
3. An answer is the text after `-> '` up to the `' : String` that ends the line just before the next prompt line `generate.cmd> `.

It refuses, writes nothing, prints one line `generate: <reason>` to stderr and exits 1 when: USE exits non-zero or times out; any line starts with `Error` or `[Error]`, or holds `Exception`; the `check` line is missing; an answer is missing; a refusal template holds a tab, a newline, `"` or `\`. When `check` reports a failure or any invariant prints `N/A`, it writes all four files, prints `generate: model check failed: <Class::invariant>` per failing invariant, and exits 3. Exit 0 otherwise.

### Generated files

All four: UTF-8, LF line ends, final newline, rows sorted by the byte order of the whole row.

| Path (under `TlaPlugin/`) | Format | Model elements read |
| --- | --- | --- |
| `src/test/resources/components.tsv` | header `component\tpackage\tports_used\tmay_use`; one row per `Component`, sorted by `name`; `ports_used` is the sorted `used.name` joined by `,`; `may_use` is the sorted `mayUse` joined by `,`; an empty set is an empty cell | `Component.name`, `pkg`, `mayUse`, `Uses` |
| `src/test/resources/arch-rules.tsv` | header `rule\tvalue`; rows `test_port\t<Port.name>` for each test port, `use_allowed\t<pkg>..` for each component with non-empty `mayUse`, `constants_in\t<pkg>..` for the component with `holdsConstants` | `Port.test`, `Component.mayUse`, `holdsConstants`, `pkg` |
| `src/test/resources/port-signatures.tsv` | header `port\tmethod\tkind\treturns\tparams`; `kind` is `static` or `instance` | `Method` and `Declares` |
| `src/main/java/org/tzi/use/tla/api/RefusalCode.java` | U1's file with two changes: the first line of the class Javadoc becomes `Generated from TlaPlugin/model/tla-plugin.use by SelfModelGenerator. Do not edit.`, and the constants are sorted by name, one per line, `\tNAME("template"),`, the last ending in `;`. The constructor and `format` stay as in U1 | `Refusal.name`, `template` (from the fourth query, `name\ttemplate` rows) |

Measured text of `components.tsv` (from `evidence/generate-transcript.txt`, tabs shown as `→`):

```
component→package→ports_used→may_use
api→org.tzi.use.tla.api→→
core→org.tzi.use.tla.core→→
read→org.tzi.use.tla.read→→org.tzi.use.main..,org.tzi.use.uml..
shell→org.tzi.use.tla.shell→org.tzi.use.tla.core.TlaGenerator,org.tzi.use.tla.read.ModelReader,org.tzi.use.tla.store.SpecWriter,org.tzi.use.tla.tlc.TlcRunner→org.tzi.use.main..,org.tzi.use.runtime..,org.tzi.use.util.Log
store→org.tzi.use.tla.store→→
tlc→org.tzi.use.tla.tlc→→
```

Measured text of `arch-rules.tsv`:

```
rule→value
constants_in→org.tzi.use.tla.api..
test_port→org.tzi.use.tla.core.CoreTestPort
test_port→org.tzi.use.tla.read.ReadTestPort
use_allowed→org.tzi.use.tla.read..
use_allowed→org.tzi.use.tla.shell..
```

Measured rows of `port-signatures.tsv` (11, after the header):

```
org.tzi.use.tla.core.CoreTestPort→emit→static→org.tzi.use.tla.api.GeneratedSpec→org.tzi.use.tla.core.Program
org.tzi.use.tla.core.CoreTestPort→plan→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.core.Program>→org.tzi.use.tla.api.LoweredModel,java.util.Set<org.tzi.use.tla.api.RefusalCode>
org.tzi.use.tla.core.CoreTestPort→withModel→static→org.tzi.use.tla.core.Program→org.tzi.use.tla.core.Program,org.tzi.use.tla.api.Ir$Model
org.tzi.use.tla.core.TlaGenerator→generate→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.api.GeneratedSpec>→org.tzi.use.tla.api.LoweredModel
org.tzi.use.tla.read.ModelReader→modelName→static→java.util.Optional<java.lang.String>→org.tzi.use.main.Session
org.tzi.use.tla.read.ModelReader→read→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.api.LoweredModel>→org.tzi.use.main.Session
org.tzi.use.tla.read.ReadTestPort→read→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.api.LoweredModel>→java.util.Optional<org.tzi.use.uml.mm.MModel>,org.tzi.use.tla.read.ConstantValues,java.util.Set<org.tzi.use.tla.api.RefusalCode>
org.tzi.use.tla.shell.TlaCommand→performCommand→instance→void→org.tzi.use.main.shell.runtime.IPluginShellCmd
org.tzi.use.tla.store.SpecWriter→clear→static→org.tzi.use.tla.api.Outcome<java.util.List<java.nio.file.Path>>→java.lang.String,java.nio.file.Path
org.tzi.use.tla.store.SpecWriter→write→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.api.SpecFiles>→org.tzi.use.tla.api.GeneratedSpec,java.nio.file.Path
org.tzi.use.tla.tlc.TlcRunner→check→static→org.tzi.use.tla.api.Outcome<org.tzi.use.tla.api.TlcVerdict>→org.tzi.use.tla.api.SpecFiles,java.nio.file.Path,org.tzi.use.tla.api.TlcRunOptions
```

### Who reads each file

| File | Reader | Change in U2 |
| --- | --- | --- |
| `components.tsv` | `ComponentTable.load()` (R1, R2) | rows now sorted by name. `ComponentTableTest` asserts U1's row order (read: `ComponentTableTest.java` line 14); it changes to look rows up by name. Row order is not behavior |
| `arch-rules.tsv` | new `ArchParameters.load()` in `org.tzi.use.tla.arch` | `ArchitectureRules` takes the test ports (R4), the USE-allowed packages (R5) and the constants package (R6) from it instead of the literals at `ArchitectureRules.java` lines 47, 63 and 77 |
| `port-signatures.tsv` | `ModelConformanceTest` | new |
| `RefusalCode.java` | the main compile | constant order and the Javadoc line |

### The command that writes them

After `gate.sh`'s test compile, from the repository root:

```
java -cp <work>/test:<work>/main:<USE core jar>:<USE gui jar> org.tzi.use.tla.model.SelfModelGenerator <USE home> TlaPlugin/model TlaPlugin
```

The drift line in section 3 prints this command.

## 3. The drift check

A new `gate.sh` step, `drift`, after step 3 (test compile) and before step 4 (jar):

1. `rm -rf "$WORK/generated"`, then run the generator with `<out dir>` = `$WORK/generated`.
2. Generator exit 1: `gate: generate FAILED`, exit 1.
3. For each of the four paths: when `$WORK/generated/<path>` and `$HERE/<path>` differ in any byte, or the committed file is missing, print to stderr `gate: drift TlaPlugin/<path> differs from the file generated from TlaPlugin/model/tla-plugin.use; regenerate it with SelfModelGenerator and commit it`.
4. Generator exit 3: its `generate: model check failed: ...` lines are already on stderr.
5. Any line of 3 or exit 3: `gate: drift FAILED`, exit 1. Otherwise `gate: drift ok`.

Every differing file gets its line; the step does not stop at the first. The pass line stays `claims live=2 pending=74 failed=0 surviving-mutants=0`; U2 adds no live claim.

### `ModelConformanceTest` (package `org.tzi.use.tla.arch`)

For each distinct `port` of `port-signatures.tsv`: load the class from the main classes; build one row per declared method that is `public` and not synthetic, as `<class>\t<name>\t<static|instance>\t<getGenericReturnType().getTypeName()>\t<getGenericParameterTypes() type names joined by ,>`; assert the set equals the table's rows for that port. On a difference the message lists each missing and each extra row. Also assert that every `ports_used` entry of `components.tsv` is a `port` of `port-signatures.tsv`.

Measured on U1's compiled classes: `TlcRunner` also declares `public static commandLine(SpecFiles, Path, Path, TlcRunOptions)` and `public static parse(String, String)`, which the shape's port signature does not list. Only `TlcRunnerTest`, in the same package, calls them (measured: grep). U2 makes both package-private. The model is not widened to fit them.

## 4. Claims

Each claim: input, command, expected output and exit code. "Gate" means `TlaPlugin/gate.sh <USE home> <tla2tools.jar> <work>` on a scratch copy of the repository with the stated edit.

| # | Plan item | Input | Command | Expected |
| --- | --- | --- | --- | --- |
| C1 | Change | `TlaPlugin/model/tla-plugin.use`, `init.cmd` of section 1 | USE `-nogui -nr` | exit 0; `checked 11 invariants ..., 0 failures.`; no `N/A`; sizes 6, 38, 11 |
| C2 | Change | the model | `SelfModelGenerator <home> TlaPlugin/model <out>` | exit 0; `<out>` holds exactly the four paths of section 2 |
| C3 | Change | C2's output | byte compare | `components.tsv`, `arch-rules.tsv` and the 11 signature rows equal the measured texts of section 2 |
| C4 | Change | C2's `RefusalCode.java` | compile, then `RefusalCode.valueOf(n).format(args)` for every U1 constant `n` with args `"a","b","c"` | 38 constants; the same string as U1's enum for every constant |
| C5 | Change | C2's `components.tsv` | `ComponentTable.parse` | the same six rows as U1's file, compared by name, `portsUsed` and `mayUse` as sets |
| C6 | Unit | U2 head | gate | exit 0; output holds `gate: drift ok`; last line `claims live=2 pending=74 failed=0 surviving-mutants=0` |
| C7 | Unit | U2 head | JUnit `ModelConformanceTest` | passes |
| C8 | Unit | U2 head | `ArchitectureTest`, `ArchitectureCaseTest` with `arch-rules.tsv` | the 15 cases of U1 give the same results as in U1 |
| C9 | Unit | committed `components.tsv` with one byte changed | gate | exit 1; stderr has the drift line naming `TlaPlugin/src/test/resources/components.tsv`, then `gate: drift FAILED`; no claims line |
| C10 | Unit | committed `arch-rules.tsv` with one byte changed | gate | as C9, naming `arch-rules.tsv` |
| C11 | Unit | committed `port-signatures.tsv` with one byte changed | gate | as C9, naming `port-signatures.tsv` |
| C12 | Unit | committed `RefusalCode.java` with one constant `EXTRA("x")` added by hand (in Java, not in the model) | gate | as C9, naming `RefusalCode.java` |
| C13 | Unit | model with one more `Refusal` in `build()`, `RefusalCode.java` not regenerated (in the model, not in Java) | gate | as C9, naming `RefusalCode.java` |
| C14 | Result | model edit: `'org.tzi.use.util.Log'` added to `read.mayUse` (an allowed edit, no invariant breaks); generated files not committed | gate | as C9: one drift line, naming `components.tsv` only. After the regenerated `components.tsv` is committed, the drift step prints `gate: drift ok` |
| C15 | Live | model edit: `insert (core, modelReader) into Uses;` in `build()` (the edge core to read) | gate | exit 1; stderr has the drift line naming `components.tsv`, `generate: model check failed: Component::R2_OnlyShellUsesPorts`, `gate: drift FAILED` |
| C16 | Unit | a port whose compiled signature differs from the table: U1's `TlcRunner` with `commandLine` and `parse` public | JUnit `ModelConformanceTest` | fails; the message names `org.tzi.use.tla.tlc.TlcRunner` with the extra rows `commandLine` and `parse` |
| C17 | Unit | a signature changed in the model only (`clear`'s `params` set to `java.nio.file.Path`) and `port-signatures.tsv` regenerated and committed | JUnit `ModelConformanceTest` | fails; names the missing row `...SpecWriter→clear→...→java.nio.file.Path` and the extra compiled row with `java.lang.String,java.nio.file.Path` |
| C18 | Unit | a model with a syntax error | `SelfModelGenerator` | exit 1; one `generate:` line; `<out>` holds no file |
| C19 | Unit | a model where `build()` leaves `Run.exitCode` undefined | `SelfModelGenerator` | exit 3; `generate: model check failed: Run::DoneHasSpec` or the `N/A` invariant named |
| C20 | Formal | `Run` steps `start(true,true,false,true)`, `readOk`, `generateOk`, `refuse`, then `check` | USE | `stage='refused'`, `files=false`, `exitCode=2`; 0 failures (measured: `evidence/steps-transcript.txt`) |
| C21 | Formal | then `start(true,true,true,true)`, `readOk`, `generateOk`, `writeOk`, `check` | USE | `stage='done'`, `files=true`, `exitCode=0`; 0 failures (measured) |
| C22 | Formal | `writeOk` with `writable=false` | USE | `[Error] 1 precondition ... canWrite` (measured). A command file must not call a step whose precondition fails: USE then pauses evaluation and refuses every later `!` and `check` (measured) |
| C23 | Formal | broken variant: `!insert (core, ModelReader) into Uses` after `build()` | USE `check` | `Component::R2_OnlyShellUsesPorts': FAILED`; one failure (measured: `evidence/broken-transcript.txt`) |
| C24 | Formal | bounds `evidence/sat.properties` | `mv -validate` then `info state`, `check` | `INFO: SATISFIABLE`; 3 components, 3 ports, 2 `Uses` links; USE `check` 0 failures (measured) |
| C25 | Formal | bounds `evidence/unsat.properties` (no component named `shell`, `Uses_min = 1`) | `mv -validate` | `INFO: UNSATISFIABLE` (measured). R2 over every state of the scope |
| C26 | Live | the plugin on its own model: `tla <dir>` in USE after loading the model | U1 plugin | every line is `Error: tla: SETTING_UNSUPPORTED ...` for `objects` (6 classes) and `step="call"` (5 steps); no file in `<dir>` (measured). An explicit refusal until U3 |

26 claims. C9 to C13 cover a drift in each generated file and a refusal code in one of the model and the enum only. C15 covers a forbidden edge. C16 and C17 cover a compiled port that differs from the table.

## 5. Formal check: `verify-tla-plugin-model`

Created with pstack `create-formal-verification-skill`. Promise: the self-model's object diagram after `init` satisfies R1 to R6 and the run invariants, the invariants reject the forbidden edge, and over a stated scope no state with a port used by a non-shell component satisfies them.

| Check | Input | Pass |
| --- | --- | --- |
| `check` after `init` | the committed model, `init.cmd` | `0 failures`, no `N/A`, no `Error` line |
| `mv -validate`, SAT | `sat.properties`: 2 to 3 components named from `shell`, `core`, `read`; 2 to 3 ports; 2 to 3 `Uses`; no `Method`, `Refusal`, `Run`, `Plugin`; `String_max = 12` | `SATISFIABLE`, and USE's `check` on that state prints `0 failures`. A SAT without that `check` counts as a failure |
| `mv -validate`, UNSAT | `unsat.properties`: names `core`, `read`, `store`; `Uses_min = 1` | `UNSATISFIABLE` |
| Steps | C20, C21 | as stated |
| Broken variant | a model copy whose `build()` adds `insert (core, modelReader) into Uses` | `check` reports `R2_OnlyShellUsesPorts` FAILED. The skill fails if it passes |

The ModelValidator runs on this model in this checkout (measured): `ci/build-and-test.sh --build-only <USE home> <out>` exits 0 and writes `ModelValidatorPlugin.jar`; with that jar in `<USE home>/lib/plugins` and USE started with `-H=<USE home>`, `mv -validate` answers. In CI, `.github/workflows/ci.yml` builds the same jar with `ci/build-and-test.sh` (read: line 80) and uploads it as artifact `plugin-jars` (lines 105 to 112). `tla.yml` builds the fork's USE with Maven (line 143) and runs `gate.sh` (line 178). The skill builds the jar with `ci/build-and-test.sh --build-only` against that USE home; whether the `tla` job can run that build in its time limit is not measured (see Gaps).

The skill never runs TLC on the self-model and never runs the prototype translator. TLC and the per-transition cases start at U11.

## 6. Files and order

| Order | File | Testable by |
| --- | --- | --- |
| 1 | `TlaPlugin/model/tla-plugin.use`, `TlaPlugin/model/generate.cmd` | C1, C20 to C25 |
| 2 | `TlaPlugin/src/test/java/org/tzi/use/tla/model/SelfModelGenerator.java` | C2, C3, C18, C19 |
| 3 | generated `components.tsv`, `arch-rules.tsv`, `port-signatures.tsv`, `RefusalCode.java`; `ComponentTableTest` by name | C4, C5 |
| 4 | `ArchParameters.java`, `ArchitectureRules.java` reading `arch-rules.tsv` | C8 |
| 5 | `ModelConformanceTest.java`; `TlcRunner.commandLine` and `parse` package-private | C7, C16, C17 |
| 6 | `TlaPlugin/gate.sh` drift step | C6, C9 to C15 |
| 7 | `.claude/skills/verify-tla-plugin-model/` (C), `.claude/skills/verify-tla-plugin/` (M: a journey for C15) | section 5 |

## Measured facts that differ from the shape or the plan

- The plan's U2 "Unit" line asks for per-edge conformance cases; section 0 corrects it.
- `TlcRunner` exposes two public static methods beyond the shape's port signature (section 3).
- The shell's port method takes `org.tzi.use.main.shell.runtime.IPluginShellCmd`; the shape's `org.tzi.use.runtime..` entry of `may_use` was written from memory, and the shell's dependence on `org.tzi.use.main..` covers it.
- The U1 plugin refuses `objects` and `step="call"` with `SETTING_UNSUPPORTED`, where the plan's decision table says a later stage refuses an open unit's setting with an `UNKNOWN_*` code.
- `ComponentTableTest` pins U1's row order; a generated, sorted table changes it.
- USE's `-q` hides every `?` answer, so the generator runs USE without it.

## Gaps

- The ModelValidator answered `UNSATISFIABLE` when the bound sets named more distinct strings than `String_max` (9 strings, `String_max = 6`), with no warning. That is a wrong verdict in silence on this model; it needs an issue.
- R5 cannot check that a `mayUse` entry is a USE package: no allowed string operation tests a prefix.
- R3 is checked to depth 2 only; R2 makes longer cycles impossible today.
- `Run` leaves out `-check` and TLC verdicts.
- No TLC run and no per-transition conformance case until U11.
- Whether the `tla` CI job can build the ModelValidator jar for the formal skill is not measured.

## Open questions

1. Should `Method` rows of test ports stay in the self-model, given they are test-only? Recommendation: keep them; R4 needs the test ports, and their signatures are the harness's contract.
2. Should R5 get a prefix check once U11 lowers a string operation that can test it? Recommendation: yes, in U11, with the operation's `StdOps` row.

## Decisions on the open questions

1. Accepted. `Method` rows of the test ports stay in the self-model.
2. Accepted. R5 gets a prefix check in U11, with the `StdOps` row of the operation that tests it.
3. The model `evidence/tla-plugin.use` is committed as `TlaPlugin/model/tla-plugin.use` with the tests, unchanged. The generator `SelfModelGenerator` is test code under `src/test/java`. The main code, `gate.sh`, the committed generated files and `RefusalCode.java` belong to the implementation.

## Notes after the tests were written

1. The tests are in the last commit of the branch. They are the reference for every name and signature, `ArchParameters.load()` included.
2. C26: the plugin today refuses its own model with one `UNKNOWN_MODEL_ELEMENT` line per class. The test accepts `SETTING_UNSUPPORTED` or `UNKNOWN_MODEL_ELEMENT` lines that name each class, and no file written. No code change is needed for C26.
3. C6 and C9 to C12 have no JUnit test: they are the drift step of `gate.sh`, which section 3 specifies. The tests run from `TlaPlugin/`, as the gate runs them.
