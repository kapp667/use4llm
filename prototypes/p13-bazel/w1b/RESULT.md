# W1b: the three checks the P13 Bazel build drops

## Question

Maven runs three checks that the P13 Bazel prototype drops without a message. They are the JPMS
module check of use-core and use-gui, Error Prone 2.41.0 on the TLA+ plugin, and Lombok members
that other targets call. Can Bazel keep each check, so that a fault Maven catches also fails the
Bazel build?

## Verdict

VERIFIED, with one correction to the premise. A Bazel mechanism keeps each check. Each mechanism
fails on its planted fault and passes without it. The P13 build did not lose Error Prone. Bazel's
bundled Error Prone caught the planted unused variable. The P13 build lost the version pin, and
the probe restores it.

| Check | Silent loss in P13 | Mechanism | Fault fails Bazel | Clean build passes |
| --- | --- | --- | --- | --- |
| 1. JPMS | Yes. Bazel built with the export removed. | `jpms/BUILD.bazel`, genrule `jpms_check`, javac with `--module-path` over both modules | Yes, with Maven's errors | Yes |
| 2. Error Prone 2.41.0 | The version only. Bundled Error Prone 2.50.0 caught the fault. | `ep/BUILD.bazel`, a VanillaJavaBuilder toolchain and Error Prone 2.41.0 as a `java_plugin`, with the flags of `pom.xml` | Yes | Yes, and the plugin tests pass |
| 3. Lombok under Turbine | Yes. A caller of a Lombok getter fails to compile. | Variant A, `--java_header_compilation=false`. Variant B, delombok use-gui into a srcjar. | Not applicable. The caller builds under A and B. | Yes, both variants |

The brief proposed `generates_api = True` on the Lombok `java_plugin`. It does not work, because
Lombok refuses to run in Turbine (row 8 below).

## Faults

- F1 deletes `exports org.tzi.use.uml.ocl.value;` from `use-core/src/main/java/module-info.java`.
- F2 adds `int w1bUnused = 42;` as the first line of `Reporter.refusals` in the TLA+ plugin.
- F3 is `lombok/LombokCaller.java`. It calls `StyleInfoProvider.getTargetClass()`, which only
  Lombok's `@Getter` generates.

## Commands and results

Every row is measured. Bazel ran as
`bazel --output_user_root=<probe root> <command> --repository_cache=<shared cache>`. Maven ran
offline with `-o`.

| # | Command | Exit | Proof |
| --- | --- | --- | --- |
| 1 | Baseline, `bazel build //use-core:use_core //use-gui:use_gui_lib //plugins/TlaPlugin:all` | 0 | `Build completed successfully, 160 total actions` |
| 2 | F1, `./mvnw -q -o -pl use-gui -am compile` | 1 | `NewObjectDiagramView.java:[45,27] package org.tzi.use.uml.ocl.value is not visible`, `(package org.tzi.use.uml.ocl.value is declared in module use.core, which does not export it)` |
| 3 | F2, `./mvnw -q -o -pl plugins/TlaPlugin -am compile` | 1 | `Reporter.java:[19,21] [UnusedVariable] The local variable 'w1bUnused' is never read.` |
| 4 | F3 in Maven, with `LombokCaller.java` copied into the plugin's main sources, same command | 0 | Maven wrote `target/classes/w1b/LombokCaller.class` |
| 5 | F1 and F2 in the P13 build, `bazel build --keep_going` of use_core, use_gui_lib and TlaPlugin | 1 | use_core and use_gui_lib built with F1. Only `//plugins/TlaPlugin:shell` failed, on `[UnusedVariable] The local variable 'w1bUnused' is never read.` from the bundled Error Prone. |
| 6 | F3 in the P13 build, `bazel build //prototypes/p13-bazel/w1b/lombok:lombok_caller` | 1 | `LombokCaller.java:10: error: cannot find symbol`, `symbol: method getTargetClass()` |
| 7 | `unzip -p JavaBuilder_deploy.jar META-INF/maven/com.google.errorprone/error_prone_core/pom.properties` | 0 | `version=2.50.0` |
| 8 | F3 with `generates_api = True` on `//use-gui:lombok_plugin` | 1 | `<>: error: Turbine is not currently supported by lombok.` |
| 9 | F3 with `--java_header_compilation=false`, variant A | 0 | `Build completed successfully, 8 total actions` |
| 10 | F2 with the Error Prone 2.41.0 toolchain, `bazel build --keep_going //plugins/TlaPlugin:TlaPlugin` | 1 | `Reporter.java:19: error: [UnusedVariable] The local variable 'w1bUnused' is never read.` Every other plugin library compiled. |
| 11 | F2 removed, same command | 0 | `Build completed successfully` |
| 12 | `bazel aquery 'mnemonic("Javac", //plugins/TlaPlugin:shell)'` | 0 | The command line holds `VanillaJavaBuilder_deploy.jar`, `local_jdk/bin/java`, `error_prone_core/2.41.0/processed_error_prone_core-2.41.0.jar` and `-Xplugin:ErrorProne -XepOpt:CheckReturnValue:Packages=org.tzi.use.tla -Xep:CheckReturnValue:ERROR -Xep:UnusedVariable:ERROR`. |
| 13 | F1, `bazel build //prototypes/p13-bazel/w1b/jpms:jpms_check` | 1 | 10 `error:` lines. The first is `NewObjectDiagramView.java:45: error: package org.tzi.use.uml.ocl.value is not visible`, the same error as row 2. |
| 14 | No fault. jpms_check, lombok_caller, TlaPlugin and use_gui, with the toolchain and variant A | 0 | `Build completed successfully, 55 total actions`, 174 s wall time, cold for the new targets |
| 15 | F3 in variant B, `bazel build //prototypes/p13-bazel/w1b/lombok:lombok_caller_delomboked`, with header compilation on | 0 | The delomboked `StyleInfoProvider.java` has `public Class<? extends DiagramView> getTargetClass()` at line 15. |
| 16 | Final run, with the toolchain registered in `.bazelrc`. `bazel test -- //prototypes/p13-bazel/w1b/... //plugins/TlaPlugin:all //use-gui:use_gui -//prototypes/p13-bazel/w1b/lombok:lombok_caller` | 0 | `core_test PASSED`, `store_test PASSED`, `Executed 2 out of 2 tests: 2 tests pass.` |

## Mechanisms

### 1. JPMS

`jpms/BUILD.bazel` defines the genrule `jpms_check`. The genrule compiles use-core with its
`module-info.java` and the ANTLR srcjar. It then compiles use-gui with Lombok as the annotation
processor. Both compiles use `--module-path`, as maven-compiler-plugin does. The genrule copies
each jar of the module path without the `processed_` prefix that rules_jvm_external adds, because
an automatic module takes its name from the file name.

The module path is the one Maven printed with `-X` for use-gui. The genrule names guava's own
required modules: failureaccess, jspecify, error_prone_annotations and j2objc. It also names four
jars that the P13 Maven install leaves out, because use-gui's `module-info.java` requires them:
desktoppanefx-core, ikonli-javafx, ikonli-core and JetBrains annotations.

The genrule lists the module path by hand, so it drifts when a `requires` line changes. The
migration should generate the list from the Maven model.

### 2. Error Prone 2.41.0

The default `java_tools` JavaBuilder embeds Error Prone 2.50.0 (row 7), and no flag selects
2.41.0. `ep/BUILD.bazel` declares `default_java_toolchain` with
`VANILLA_TOOLCHAIN_CONFIGURATION`, read in rules_java 9.9.0 at
`toolchains/default_java_toolchain.bzl:121-125`. That configuration runs the JDK's own javac
through VanillaJavaBuilder, which contains no Error Prone. A `java_plugin` with no
`processor_class` puts Error Prone 2.41.0 and EISOP dataflow 3.41.0-eisop1 on the processor path.
rules_java documents that use for Error Prone plugins at `java/common/rules/java_plugin.bzl:37-43`.
The plugin libraries pass the javac flags of `plugins/TlaPlugin/pom.xml`. The `-Xplugin:` flag is
quoted as one argument, because Bazel splits `javacopts` as a shell does.

The probe measured these facts while it built the toolchain:

- `VANILLA_TOOLCHAIN_CONFIGURATION` sets `java_runtime = None`. Analysis then crashes Bazel with a
  NullPointerException in `create_compilation_action`. The probe sets
  `java_runtime = "@bazel_tools//tools/jdk:current_host_java_runtime"`. Javac then runs on the
  local JDK 21, the JDK that Maven uses.
- `misc` drops the default `-Xep:` options, because plain javac rejects them.
- The toolchain applies to the whole build, so use-core and use-gui drop `-XepDisableAllChecks`.
  Without the toolchain, Error Prone 2.50.0 runs on use-core and fails on two real bugs, listed
  below.
- The P13 build ran javac on the remote JDK 25 (`remotejdk25_linux/bin/java`, row 5). The
  vanilla toolchain runs javac on the local JDK 21.

### 3. Lombok under Turbine

- `generates_api = True` makes Turbine run Lombok, and Lombok refuses (row 8).
- Variant A, `--java_header_compilation=false`, compiles every dependent against the full class
  jar. It works (row 9), but it turns header compilation off for the whole graph.
- Variant B, in `lombok/BUILD.bazel`, runs delombok on use-gui into a srcjar with the genrule
  `use_gui_delombok`. A plain `java_library` compiles that srcjar. Header compilation stays on
  (row 15).
- Delombok must run without `module-info.java`. With the file present, delombok resolves in module
  mode, finds no module and writes the sources back unchanged. Delombok exits 0 in both cases, so
  a missing expansion shows only as a compile error in a caller.

## Bugs found, not fixed

- `use-core/src/main/java/org/tzi/use/uml/ocl/type/TypeImpl.java:79`. `conformsTo(Type)` calls
  itself without a condition. Error Prone 2.50.0 reports `InfiniteRecursion`.
- `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java:218`.
  `if (null != null)` is always false. Error Prone 2.50.0 reports `IdentityBinaryExpression`.

## Open

- The choice between Lombok variants A and B is open. The probe measured neither variant's cost
  on the whole build. It did not compare the delomboked classes with the classes that javac and
  Lombok produce.
- The JPMS genrule recompiles both modules after any change to either. That cost is inferred, not
  measured. rules_java 9.9.0 compiles `java_library` on the class path, and the probe did not
  look for a modular alternative.
- Error Prone 2.41.0 runs only on targets that list the `java_plugin`, as in Maven. No check yet
  fails when a new plugin library omits it.
- The extra Maven artifacts are unpinned. They resolve from the local Maven repository first,
  because Maven Central answered HTTP 429 during the probe.
- Row 4 placed the caller in the TLA+ plugin, the only Maven module that depends on use-gui. The
  row shows that Maven compiles a caller of a Lombok getter in another module.

Note on `probe.diff`: the probe listed a local Maven cache first in the `repositories` of `w1b_jpms` and `w1b_ep`, after Maven Central answered HTTP 429. The published diff omits that entry.
