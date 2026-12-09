# Guard unit, lot P: rules generated from the self-model

## Goal

The plugin is never wrong in silence, and its Java code conforms to `TlaPlugin/model/tla-plugin.use` in both directions. Today an agent can add file I/O or reflection to `core`, a destructive class to `api`, hidden public members to a port, or a second shell command, and every check passes. This lot closes those routes with rules that read tables generated from the self-model.

Labels: measured (run on a copy of `origin/TLA+` with every change below applied), read (file and line), inferred. The tried diff is `evidence/fix-1.diff`. Its gate run ends `claims live=14 pending=62 failed=0 surviving-mutants=0`, exit 0, 299 JUnit tests (measured, `evidence/gate-fix-1.txt`).

## 1. Data shapes

### Model change

| Element | Change | Values in `Plugin::build` |
| --- | --- | --- |
| `Component.effects : Set(String)` | new | read `{useModel}`, shell `{console}`, store `{fs}`, tlc `{fs, process}`, core and api `{}` |
| `Component.effectOwner : String` | new. The one class of the component that may use its effects, or `''` for every class | shell `org.tzi.use.tla.shell.Reporter`, others `''` |
| `Component.kinds : Set(String)` | new. The kinds of type the component may declare, empty for any kind | api `{record, enum, sealed interface, exception}`, others `{}` |
| `class Entry` (`@tla(objects="2")`) | new: `name`, `iface`, `shellCmd`, `label`, `help : String` | `TlaPlugin`, `org.tzi.use.runtime.IPlugin`, `''`, `TLA+ plugin`, `''`. `TlaCommand`, `org.tzi.use.runtime.shell.IPluginShellCmdDelegate`, `tla`, `Generate a TLA+ spec`, `tla [-check] [-tlc <jar>] <outDir>` |
| `association Enters` | new: `Component [1] role home`, `Entry [*] role entries` | both entries in shell |
| `Refusal.template` | exists | unchanged |

`tlc` has the `fs` effect: `TlcRunner` uses `java.nio.file.Files`, `java.io.File` and `java.io.InputStream` (measured, `jdeps -verbose:class`). The study's "only `store` has `fs`" does not hold.

### Invariants added (11 to 19)

```
context Component inv R7_EffectsClosed:
  self.effects->forAll(e | Set{'console', 'useModel', 'fs', 'process'}->includes(e))
context Component inv R7_PureCoreAndApi:
  (self.name = 'core' or self.name = 'api') implies self.effects->isEmpty()
context Component inv R7_EffectHomes:
  (self.effects->includes('console') implies self.name = 'shell')
  and (self.effects->includes('useModel') implies self.name = 'read')
  and (self.effects->includes('process') implies self.name = 'tlc')
  and (self.effects->includes('fs') implies (self.name = 'store' or self.name = 'tlc'))
context Component inv R14_ConsoleOwner:
  (self.effects->includes('console') implies self.effectOwner <> '')
  and (self.effectOwner <> '' implies (self.effectOwner.size() > self.pkg.size() + 1
    and self.effectOwner.substring(1, self.pkg.size() + 1) = self.pkg.concat('.')))
context Component inv R11_KindsOfTheConstantsHome:
  self.kinds->forAll(k | Set{'record', 'enum', 'sealed interface', 'exception'}->includes(k))
  and (self.holdsConstants = self.kinds->notEmpty())
context Entry inv R10_EntryInShell:
  self.home.name = 'shell'
context Entry inv R10_OneMainOneCommand:
  Entry.allInstances()->select(x | x.iface = 'org.tzi.use.runtime.IPlugin' and x.shellCmd = '')->size() = 1
  and Entry.allInstances()->select(x | x.iface = 'org.tzi.use.runtime.shell.IPluginShellCmdDelegate' and x.shellCmd <> '')->size() = 1
  and Entry.allInstances()->forAll(x | x.iface = 'org.tzi.use.runtime.IPlugin' or x.iface = 'org.tzi.use.runtime.shell.IPluginShellCmdDelegate')
context Entry inv R10_CommandIsThePortAndItsUsage:
  self.shellCmd <> '' implies (self.home.offered->exists(p | p.name = self.name)
    and Refusal.allInstances()->exists(r | r.name = 'TLA_USAGE' and r.template = 'usage: '.concat(self.help)))
```

USE `check` after `Plugin::build`: `checked 19 invariants ..., 0 failures.` (measured, `evidence/use-check.txt`). With `core.effects := Set{'fs'}`, `R7_EffectHomes` and `R7_PureCoreAndApi` fail and no other (measured, `evidence/use-check-broken.txt`).

### Generated files

`generate.cmd` gains three queries. `SelfModelGenerator` expects 7 answers, not 4, and writes 4 more files. The gate's drift step lists all 8.

| File | Header | Rows today | Source |
| --- | --- | --- | --- |
| `src/test/resources/effects.tsv` | `component	effect	owner` | 5: read useModel, shell console Reporter, store fs, tlc fs, tlc process | `Component.effects`, `effectOwner` |
| `src/test/resources/kinds.tsv` | `package	kind` | 4, all `org.tzi.use.tla.api` | `Component.kinds` |
| `src/test/resources/entries.tsv` | `class	interface	shellcmd	label	help` | 2 | `Entry` |
| `TlaPlugin/useplugin.xml` | XML | 1 command | `entries.tsv` rows with a `shellcmd`. `SelfModelGenerator.pluginXml` escapes `& < > "`. Plugin version `0.1` and publisher `use4llm` stay constants of the generator: a wrong value cannot make a run wrong in silence, so the level-of-detail rule keeps them out of the model |

The regenerated `useplugin.xml` is byte-identical to the committed one (measured: no drift line). The gate's jar step reads the main class from `entries.tsv`, the row whose interface is `org.tzi.use.runtime.IPlugin`, instead of the literal `org.tzi.use.tla.shell.TlaPlugin`.

### Hand-kept table

`src/test/resources/effect-jdk.tsv`, header `effect	kind	name`, `kind` in `package`, `class`, `member`. It maps each effect to JDK names. It stays out of the model because the JDK is not a component boundary.

| Effect | Rows |
| --- | --- |
| `none` (every component) | packages `java.lang`, `java.lang.invoke`, `java.lang.runtime`, `java.util`, `java.util.function`, `java.util.regex`, `java.util.stream`, `java.math`, `java.nio.charset`. Classes `java.nio.file.Path`, `java.security.MessageDigest`, `java.security.NoSuchAlgorithmException` |
| `console` | classes `java.io.PrintStream`, `org.tzi.use.util.Log`. Members `java.lang.System.out`, `java.lang.System.err` |
| `fs` | packages `java.io`, `java.nio.file`, `java.nio.file.attribute` |
| `process` | package `java.util.concurrent`. Classes `java.lang.Process`, `ProcessBuilder`, `ProcessHandle`, `Runtime`, `Thread` |
| `never` (no component) | classes `java.lang.ClassLoader`, `StackWalker`, `ThreadLocal`. Members `Class.forName`, `getMethod`, `getMethods`, `getDeclaredMethod`, `getDeclaredMethods`, `getField`, `getDeclaredField`, `getConstructor`, `getDeclaredConstructor`, `getResource`, `getResourceAsStream`, `MethodHandles.lookup`, `publicLookup`, `privateLookupIn`, `System.exit`, `getenv`, `getProperty`, `setProperty`, `currentTimeMillis`, `nanoTime`, `in` |

The exact rows are in the tried diff.

## 2. Rules

Every rule reads a table. None is a scanner written for the purpose. "JUnit" means the gate's step 5.

| Rule | Checks | Reads | Tool | Gate step |
| --- | --- | --- | --- | --- |
| R2 fix | One R2 rule per component row. `ArchitectureRules.all` keys each as `R2 <component>`, so no row is lost to `map.merge` (read: `ArchitectureRules.java:85` kept only the first) | `components.tsv` | ArchUnit | JUnit |
| R7a | A class of component C depends on a JDK class (`java..`, `javax..`, `jdk..`, `sun..`) only when a row of `none` or of an effect of C names it or its package, and no row of an effect that C lacks names the class | `effects.tsv`, `effect-jdk.tsv` | ArchUnit `onlyDependOnClassesThat` | JUnit |
| R7b | A class of C accesses no member that a row of an effect C lacks names, `never` included | same | ArchUnit `accessTargetWhere` | JUnit |
| R8 | Every public class outside `api` is in the allowed set: the ports of `port-signatures.tsv`, the classes of `entries.tsv`, then, to a fixed point, every plugin class outside `api` that a public method, public constructor or public field of an allowed class names in its generic signature, and every permitted subclass of an allowed sealed type | `port-signatures.tsv`, `entries.tsv` | reflection to build the set, ArchUnit to check it | JUnit |
| R9 | `ModelConformanceTest.compiledRows` reads `getMethods()` without the methods that `Object` declares, adds one row `public field <name>` per `getFields()` and one row `public nested class <name>` per `getClasses()`. Each is an extra row against the table | `port-signatures.tsv` | reflection | JUnit |
| R10 | For each interface of `entries.tsv`, the classes that implement it are exactly the rows with that interface. `useplugin.xml` and the jar main class are generated | `entries.tsv` | ArchUnit `implement`, gate drift and jar steps | JUnit, drift, jar |
| R11 | Every class of a package in `kinds.tsv` is a record, an enum or an enum constant body, a sealed interface, or a `Throwable` subclass, as its rows allow | `kinds.tsv` | ArchUnit with `JavaClass.reflect()` | JUnit |
| R12 | `Refusal` is `record Refusal(RefusalCode code, Site site, List<String> args)`. `message()` returns `code.format(args.toArray())`. The compact constructor throws `PluginError` when the number of arguments differs from the number of `{}` slots of the template | `RefusalCode`, generated from `Refusal.template` | the type, javac | main compile, JUnit |
| R13 | `ComponentTable.allowedFor` allows a used port by its exact name only. A nested type of a port is allowed only through the rules that allow any type, such as `api..` | `components.tsv` | ArchUnit (R2) | JUnit |
| R14 | In a component whose `effects.tsv` rows name an owner, no class other than the owner and its nested classes depends on a class, or accesses a member, of those effects | `effects.tsv`, `effect-jdk.tsv` | ArchUnit | JUnit |
| R15 | No call drops the result of a method declared in `org.tzi.use.tla..` | none | Error Prone `-XepOpt:CheckReturnValue:Packages=org.tzi.use.tla`, appended to the `-Xplugin:ErrorProne` argument | main compile |
| R16 | No `@SuppressWarnings` in `src/main/java` | `TlaPlugin/checkstyle.xml`: `Checker`, `TreeWalker`, `SuppressWarnings` with `format` `^.*$` | Checkstyle 10.21.1 | new step 2b `checkstyle`, after `main-compile` |

R7a, R7b and R14 treat `effect-jdk.tsv` class names with `$` written as `.`. R7 applies to every component, not only to `core` and `api`, so a `read` class that opens a file fails as `core` does.

New pinned jar, one row of `TlaPlugin/libs.tsv`. It downloads through the proxy from github.com (measured, exit 0). Maven Central has no all-in-one Checkstyle jar.

```
checkstyle-10.21.1-all.jar	https://github.com/checkstyle/checkstyle/releases/download/checkstyle-10.21.1/checkstyle-10.21.1-all.jar	bbcdb8f2a30c1d10715a4ed5a45ae2a5d2d049b7002f70292ed0906ba4f2309e
```

## 3. Claims

Each pair is one passing claim on the main classes after the fixes and one failing claim on a planted fixture. A fixture lives in `src/test/fixtures/java`, or in a new folder that no main compile reads, and never in `src/main`. Package names are relative to `org.tzi.use.tla`. "Names" means the failure message contains both strings.

| Id | Rule | Input | Expected |
| --- | --- | --- | --- |
| P1 | R7a, R7b | the main classes | no violation (measured) |
| P2 | R7a | route 1: `core.CoreWritesFile` calls `java.nio.file.Files.writeString` | fails, names `CoreWritesFile` and `java.nio.file.Files` |
| P3 | R7b | route 2: `core.CorePrints` reads `System.out` | fails, names `CorePrints` and `java.lang.System.out` |
| P4 | R7a, R7b | route 3: `core.CoreReflects` calls `Class.forName(...).getMethod(...).invoke(...)` | fails, names `CoreReflects`, `java.lang.Class.forName` and `java.lang.reflect.Method` |
| P5 | R7a | `read.ReadWritesFile` calls `Files.delete` | fails, names `ReadWritesFile` and `java.nio.file.Files` |
| P6 | R7a | `tlc.TlcThread` starts a `java.lang.Thread`. `tlc` has `process` | no violation |
| P7 | R11 | the main classes | no violation (measured) |
| P8 | R11, R7a | route 4: `api.ApiDeletes`, a final class whose static method calls `Files.delete` | R11 fails naming `ApiDeletes`. R7a fails naming `java.nio.file.Files` |
| P9 | R8 | the main classes | no violation (measured) |
| P10 | R8 | route 5: `store.FixturePort`, a fixture port in a fixture table, with a public nested class `Raw` that no signature names | fails, names `FixturePort$Raw` |
| P11 | R8 | `read.NoConstants` and `read.Valued`, permitted subclasses of `ConstantValues`, which `ReadTestPort.read` names | both in the allowed set |
| P12 | R9 | the real ports and `port-signatures.tsv` | empty report (measured) |
| P13 | R9 | route 5: `FixturePort` with a public static field `RAW`, a public nested class `Raw`, and a public static method `leak()` inherited from a package-private base, with a table that lists only its own method | exactly 3 extra rows: `public field RAW`, `public nested class ...FixturePort$Raw`, `leak` |
| P14 | R10 | the main classes | no violation (measured) |
| P15 | R10 | route 6: `shell.ShellDebugCommand implements IPluginShellCmdDelegate` | fails, names `ShellDebugCommand`. R8 fails on it too |
| P16 | R10 | drift: the model with a second `Entry` whose `shellCmd` is `debug` | `R10_OneMainOneCommand` fails in USE `check`, and the generator exits 3 naming it |
| P17 | R12 | for every `RefusalCode` c and a list of strings whose length is the slot count of c | `Refusal.of(c, Site.none(), args).message()` equals the template with each `{}` replaced in order |
| P18 | R12 | `Refusal.of(RefusalCode.CONSTANTS_UNSET, Site.none())`, a 1-slot template with no argument | throws `PluginError` with message `CONSTANTS_UNSET takes 1 arguments, got 0` |
| P19 | R12 | `Refusal.class.getRecordComponents()` | names `code`, `site`, `args`. No component is named `message` |
| P20 | R12 | `tla -check <dir>` with no `-tlc` jar | refusal `TLC_JAR_MISMATCH` with the template text. `TlaCommand.checkWith` uses `Refusal.of` |
| P21 | R13 | `shell.ShellUsesPort` (existing fixture) | no violation |
| P22 | R13 | `shell.ShellUsesRaw` depends on `store.FixturePort$Raw`, with a fixture row in which shell uses `FixturePort` | R2 for shell fails, names `FixturePort$Raw` |
| P23 | R14 | the main classes | no violation (measured) |
| P24 | R14 | `shell.ShellLogs` calls `org.tzi.use.util.Log.error` | fails, names `ShellLogs` and `org.tzi.use.util.Log` |
| P25 | R15 | `src/main/java` with the flag | main compile passes (measured) |
| P26 | R15 | route 8: a fixture in package `core` that calls `TlaGenerator.generate(null);` as a statement, compiled with the main compile's flags | javac exits non-zero, output contains `[CheckReturnValue]` and the fixture's file name. A gate step `planted-errorprone` runs it and fails when javac exits 0 |
| P27 | R16 | `src/main/java` | Checkstyle exit 0 (measured) |
| P28 | R16 | route 7: a fixture source with `@SuppressWarnings("unchecked")` | Checkstyle exit non-zero, output contains `[SuppressWarnings]` and the file name. A gate step `planted-checkstyle` runs it and fails when Checkstyle exits 0. The same check failed on the base at `api/InternalError.java:7` (measured) |
| P29 | R2 fix | `ArchitectureRules.all(ComponentTable.load())` | holds 6 keys `R2 <component>`, one per row |

### Tests that read the generated tables

| Test | Today | After |
| --- | --- | --- |
| `ArchitectureTest.everyRowOfTheTableNamesAnExistingPackageOfTheMainClasses` | `assertEquals(6, ...)` | drop the literal. The loop above it already checks each row |
| `ArchitectureTest.theMainClassesFollowEveryRule` | a second R2 loop hides the merge bug | drop the loop. `all` carries one R2 per row |
| `ModelConformanceTest.theTableCoversTheElevenMethodsOfTheSevenPorts` | literals 7 and 11 | ports equal the `Port` objects and rows equal the `Method` objects of the model, both read from USE answers, as `SelfModelUseTest` gets them |
| `SelfModelUseTest` | `checked 11 invariants`, 4 places, and `-> 6`, `-> 11` | the invariant count of `tla-plugin.use`, counted as lines that start with `context ` and contain ` inv `. The component and method counts from `components.tsv` and `port-signatures.tsv` |
| `SelfModelGeneratorTest` | the 4 generated files, 2 places | the 8 files of the drift list. The trial changed the literal list to 8 names (measured: 2 failures before, 0 after) |

## 4. The fixes

| Finding | File, method, line | Smallest change |
| --- | --- | --- |
| `read.Source` is public and no signature names it | `read/Source.java:16` | make the record package-private. `ModelReaderTest` sits in the same package and keeps compiling (measured) |
| `read.Valued`, `read.NoConstants` | none | no code change. R8 follows the permitted subclasses of `ConstantValues`, which `ReadTestPort.read` names. A caller needs them to build a `ConstantValues` |
| `shell.TlaPlugin` | none | no code change. The model's `Entry` names it, so R8 and R10 allow it |
| `TlaCommand.checkWith` builds a `Refusal` directly | `shell/TlaCommand.java:79` | `Refusal.of(RefusalCode.TLC_JAR_MISMATCH, Site.none())` |
| `Refusal` takes any message | `api/Refusal.java:4` | R12's type change |
| `CheckPlanner.plan` drops the result of `emit` | `core/CheckPlanner.java:41` | a private `emitChecked(Program)` returns `Outcome<GeneratedSpec>`: `Ok` of the emitted spec, or `Refused` with `NAME_CLASH` on `Emitter.Clash`. `plan` returns `Refused` when `emitChecked` is refused, else `Ok(program)`. No port signature changes |
| `@SuppressWarnings("JavaLangClash")` on `api.InternalError` | `api/InternalError.java:7` | rename the class to `PluginError` in `src/main`, `src/test` and `shape.md`, and drop the annotation. Under the old name, a class that forgets the import gets `java.lang.InternalError` with no warning, and a `catch` of it misses the plugin's error. The console text `INTERNAL_ERROR` stays |

Every fix and rule above is in `evidence/fix-1.diff`: 25 files, 466 insertions, 49 deletions (measured, `git diff --stat`). No file has a carriage return. The trial rules sit in one test class, `arch/ClosingRulesTrial.java`. The implementer moves them into `ArchitectureRules` as named rules. The fixtures and the gate steps `planted-errorprone` and `planted-checkstyle` are not in the tried diff.

## 5. Verification skills

`verify-tla-plugin-model` gains these checks:

| Check | Expected | Broken variant |
| --- | --- | --- |
| `check` after `Plugin::build` | 19 invariants, 0 failures | `core.effects := Set{'fs'}` fails `R7_EffectHomes` and `R7_PureCoreAndApi` (measured) |
| ModelValidator, scope of up to 6 components and 2 entries | no state satisfies the invariants with `console` outside shell, or with 2 shell commands. A SAT verdict counts only when USE's `check` accepts the state | drop `R7_EffectHomes`: the validator finds a state with `console` in `core`, and `check` accepts it |
| Regenerated `useplugin.xml` and `entries.tsv` | byte-identical to the committed files | an `Entry` with `shellCmd` `debug` fails `check`, and the generator exits 3 |

The coverage record lists the 8 new invariants. The sync commit moves to the commit that lands this lot.

## Open questions

1. **Transitions that `Run` lacks.** `Run` has no `-check` stage, no `PluginError`, and no refused `SpecWriter.clear` (read: `tla-plugin.use`, class `Run`. `TlaCommand.java:46` and `:103`). A refused `clear` leaves files on disk, and `RefusedLeavesNoSpec` cannot state that. Recommendation: leave them to the unit of R17. Adding them changes the invariants and the U11 cases, which is not small.
2. **A bypass of R15.** Error Prone accepts `var unused = f();` as a use, and `UnusedVariable` exempts the name `unused`. Recommendation: open an issue. Add a Checkstyle `LocalVariableName` module that refuses the name `unused` only if an agent uses it.
3. **`java.nio.file.Path` in the effect-free list.** `Path.toAbsolutePath` reads the working directory. Recommendation: keep it. `core` and `api` call no such method today, and R7b can deny the member when one appears.
4. **The hand-kept JDK table.** It is the one table of these rules that the model does not generate. Recommendation: keep it by hand. It describes the JDK, not a boundary of the plugin.

## Decisions on the open questions

1. Accepted: the missing `Run` transitions stay with the unit of R17. The plan names them in that unit's section.
2. Not accepted as an issue. The route is known, and agents take the shortest route, so it is closed now. R15b: Error Prone runs `UnusedVariable` at ERROR on `org.tzi.use.tla`, and the Checkstyle config adds a `LocalVariableName` module whose format refuses a local variable whose name starts with `unused` or `ignored`. Claims: P30, `var unused = f();` with `f` returning `Outcome` fails Checkstyle and names the file and line. P31, `var x = f();` with `x` never read fails Error Prone `UnusedVariable`. Both are planted through the `planted-checkstyle` and `planted-errorprone` gate steps.
3. Accepted: `Path` stays in the effect-free list.
4. Accepted: the JDK table stays hand-kept.
5. R11 is dropped. Measured on the test commit: as written, R11 refuses `api.Ir`, a final class that only holds the IR's nested types, and `api.ModuleName`, a final class whose private constructor makes `ModuleName.of` the only way to build one. Turning `ModuleName` into a record would expose its canonical constructor and let an invalid name exist, which breaks type-system discipline. An exemption for final classes with private constructors would also admit `ApiDeletes`, so R11 would catch nothing that R7a does not: R7a already refuses route 4, because `api` has no effect and `ApiDeletes` calls `Files.delete`. So the model loses `Component.kinds` and `R11_KindsOfTheConstantsHome`, the generator no longer writes `kinds.tsv` (7 generated files, not 8), P7 is deleted, and P8 expects only the R7a violation naming `java.nio.file.Files`.
