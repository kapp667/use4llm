# W2: a generator from the Maven model to Bazel, with parity on the TLA+ plugin

## Question

Can the smallest generator turn the Maven build model into `MODULE.bazel` and `BUILD.bazel` files
whose build has parity with Maven on `plugins/TlaPlugin`? Parity means the same compile and test
classpaths, the same test cases run with the same verdicts, and the same jar entries.

## Verdict

VERIFIED for `use-plugin-tla`. `tools/parity.py` prints `PARITY OK` with 4 kept differences. A
dependency removed from `plugins/TlaPlugin/pom.xml` makes it print `PARITY FAILED` and name that
dependency. A second generator run changes no file. The modules `use-core` and `use-gui` build, but
their own tests were not compared.

## Files

| File | Bin | Role |
| --- | --- | --- |
| `tools/gen_bazel.py` | G | Reads the effective POM and writes `MODULE.bazel`, the root `BUILD.bazel` and one `BUILD.bazel` per module or referenced folder. A file is written only when its content changes. |
| `tools/maven_baseline.sh` | | Captures the Maven baseline. It keeps the effective POM, `dependency:list` with scopes, the Surefire and Failsafe reports, and the jar entries. |
| `tools/parity.py` | | Compares Bazel with the baseline. Reads the `--classpath` of the `Javac` actions with `bazel aquery`, the `test.xml` files under `bazel-testlogs`, and the built jar. |
| `bazel/defs.bzl`, `bazel/BUILD.bazel`, `bazel/in_dir.sh`, `bazel/use4llm/bazel/JUnit5Runner.java` | R | Rules written once. They hold the ANTLR 3 srcjar, the jar with a `Main-Class`, the `place` rule for `dependency:copy` and `resources:copy-resources`, the `classes_dir` rule for Failsafe `classesDirectory`, the per-class test macro, the JUnit Platform runner, and the Lombok `java_plugin`. |
| `.bazelrc`, `.bazelversion` | R | Copied from the P13 prototype, plus `--experimental_strict_java_deps=off` and `--nojava_header_compilation`. |
| `w2/baseline/` | | The Maven baseline. The `properties`, `system-out` and `system-err` elements are removed from the reports, because they hold local paths. |
| `w2/parity-keep.tsv` | | The kept differences and their reasons. |
| `w2/parity.out`, `w2/parity-fault.out`, `w2/gen-rerun.out` | | The outputs quoted below. |

The generator reads these parts from the effective POM alone:

- the `maven.install` artifacts and versions, the per-artifact exclusions, and the repositories
- the source and resource roots, with the `build-helper` roots
- the `javacopts` from `compilerArgs` and `proc`, and the annotation processors
- the dependencies with their scope
- the Surefire and Failsafe includes, excludes and `systemPropertyVariables`
- the `download-maven-plugin` URL and sha256
- the grammar concat lists of `maven-antrun-plugin` and the ANTLR tool version
- the assembly and jar manifests
- the use home layout of `dependency:copy` and `resources:copy-resources`

## Commands and results

Every Bazel command ran with `--output_user_root` set to a probe folder and
`--repository_cache` set to the shared cache. Bazel was 8.4.2, from `.bazelversion`.

| # | Command | Exit | Output that proves it (measured) |
| --- | --- | --- | --- |
| 1 | `tools/maven_baseline.sh plugins/TlaPlugin w2/baseline`, which runs `./mvnw -B verify dependency:list -pl plugins/TlaPlugin -am` | 0 | `BUILD SUCCESS`. TlaPlugin has Surefire `Tests run: 1` and Failsafe `Tests run: 330`, with 0 failures. |
| 2 | `gen_bazel.py w2/baseline/effective-pom.xml use-plugin-tla` | 0 | `8 files` written. Version conflict reported for `junit-jupiter`, kept 5.11.4, dropped 5.7.0. |
| 3 | `RJE_UNSAFE_CACHE=1 REPIN=1 bazel run @use_maven//:pin` | 0 | `maven_install.json` with 70 artifacts. |
| 4 | `bazel build //plugins/TlaPlugin:TlaPlugin_jar` | 0 | `192 total actions`. TlaPlugin compiles with `-Xlint:all -Werror` and the `-Xep` flags. |
| 5 | `bazel test //plugins/TlaPlugin:surefire //plugins/TlaPlugin:failsafe` | 0 | `28 tests pass`, 1 Surefire class and 27 Failsafe classes. |
| 6 | `parity.py w2/baseline w2/baseline/effective-pom.xml use-plugin-tla w2/parity-keep.tsv` | 0 | `maven: 331 test cases; bazel: 331 test cases`, 4 kept lines, `PARITY OK`. |
| 7 | `gen_bazel.py` again on the same input | 0 | `8 files, 0 changed`. |
| 8 | Planted fault. Delete the `archunit` dependency from `plugins/TlaPlugin/pom.xml`, then run `./mvnw -B -q help:effective-pom -Pchecks,oracle`, `gen_bazel.py` and the pin. | 0, 0, 0 | `MODULE.bazel` and `plugins/TlaPlugin/BUILD.bazel` rewritten. |
| 9 | `parity.py` on the fault | 1 | `test-classpath: only in Maven: com.tngtech.archunit:archunit:1.3.0`, `test-classpath: only in Maven: org.slf4j:slf4j-api:2.0.12`, `PARITY FAILED: 2 differences`. `slf4j-api` comes in through `archunit`. |
| 10 | `bazel build //plugins/TlaPlugin:use-plugin-tla_tests` on the fault | 1 | 100 `error:` lines. The first is `package com.tngtech.archunit.core.domain does not exist`. |
| 11 | Restore the POM, regenerate, run `parity.py` | 0 | `PARITY OK`. |

Before step 9, the first `parity.py` run on the fault failed in another way. `MODULE.bazel` had
changed without a pin, so rules_jvm_external refused the build and `aquery` failed. The check
failed, but it did not name the dependency. Run the pin after each generation.

## Kept differences

`org.eclipse.jdt:org.eclipse.jdt.annotation:2.2.600` and `org.projectlombok:lombok:1.18.42` are on
the Bazel compile and test classpaths and not on Maven's. Both have scope `provided` in `use-gui`.
Maven does not pass a provided dependency on to dependents. Bazel puts every transitive compile jar
of `//use-gui:use-gui` on the javac classpath of its dependents (inferred from the classpath
measured above). No attribute of `java_library` hides a dependency from that classpath (inferred).

## Fixes the parity check forced

Each row is a difference the check found, and the rule that removed it.

| Difference found | Fix |
| --- | --- |
| 14 of 28 test classes failed. Test properties held runfiles-relative paths, and the tests start `java` and TLC in another folder. | Every path property becomes `${TEST_SRCDIR}/${TEST_WORKSPACE}/...`. The Java test launcher expands it, because it puts the `jvm_flags` unquoted into a bash array (read, line 295 of the generated launcher script). |
| `NoSuchFileException: src/test/resources/components.tsv` | Surefire and Failsafe run in the module folder. `bazel/in_dir.sh` starts each test there, and the module's files are test data. Setting `-Duser.dir` broke the launcher's relative classpath. |
| `ArchitectureTest` reports "no class in org.tzi.use.tla.api". | The POM sets Failsafe `classesDirectory` because ArchUnit's `importPath` finds no class in a jar. `classes_dir` unpacks the library jar to a folder first on the test classpath. |
| `org.tzi.use:use-plugins:7.5.0` only in Bazel | A bug in `parity.py`. The folder `plugins/` matched before `plugins/TlaPlugin/`. The longest module folder now matches first. |

## Gaps with the P13 prototype's hand-written BUILD files

The prototype files compared are `use-core/BUILD.bazel`, `use-gui/BUILD.bazel`,
`plugins/TlaPlugin/BUILD.bazel` and `p2p/tla-plugin/BUILD.bazel` of
`origin/claude/p13-bazel-proto-1796995065` (read).

| Gap | Prototype | Generated | Why |
| --- | --- | --- | --- |
| Target granularity | TlaPlugin is split into `api`, `core`, `read`, `store`, `tlc` and `shell` libraries, one per package. | One `java_library` per Maven module. | The Maven model has one module. The package split is the W1a question. |
| Plugin jar | `java_binary` with `deploy_env = ["//use-gui:use_gui"]` and a `Main-Class` manifest line. | `jar_with_main_class`, which adds `Main-Class` to the library jar. | With one library, the library jar holds only the plugin's classes. A split needs the deploy jar. |
| Tests | `ConsoleLauncher` with `--select-package`, for the `store` and `core` packages only. Two properties, `tla.handover` and `tla.tlc.jar`. | One test per class that the Surefire or Failsafe includes select, 28 targets and 331 test cases. All 7 properties, the use home, the module folder as working folder, the classes folder, and an XML report per class. | The generator reads every test execution of the POM. The prototype covered the cases its question needed. |
| `use-gui` dependencies | Chosen by source use. Leaves out `controlsfx`, `formsfx-core`, `validatorfx`, `ikonli-javafx`, `bootstrapfx-core`, `tilesfx` and `fxgl`. Names `jline` and `antlr-runtime` directly. Uses the `_linux` JavaFX labels. | Every POM dependency, with its exclusions. Transitive use works through `--experimental_strict_java_deps=off`. JavaFX classifiers come from resolution. | The generator copies the model. Dropping unused dependencies is a POM change, not a translation. |
| Lombok | `java_plugin` with `generates_api = False`, and Lombok in `deps`. | The same `java_plugin` in `//bazel`, Lombok in `deps` as a provided dependency, and `--nojava_header_compilation`. | The header compiler does not run Lombok, so dependents of `use-gui` would miss generated members (inferred). Not tested without the flag. |
| `javacopts` | `-nowarn` on `use-core` and `use-gui`. | `-XepDisableAllChecks` only. | Maven sets no warning flag for those modules. Bazel prints their warnings, and the build passes. |
| Folders read by tests | One `handover` filegroup in `p2p/tla-plugin`. | A package for `p2p/tla-plugin` with `plan.md`, and a package for `p2p/tla-plugin/handover`. | The generator puts a filegroup in the folder of each path that a test property names. |
| Maven artifacts | Written by hand, with a global `excluded_artifacts = ["xml-apis:xml-apis"]` and `junit-platform-console-standalone`. | One `maven.artifact` tag per dependency with exclusions. The runner adds `junit-platform-launcher`, `junit-platform-reporting` and `junit-platform-engine` at the platform version of `junit-jupiter`. | Each exclusion in the POM belongs to one dependency. |

Both builds run the Error Prone that Bazel bundles, through `-Xep` flags. Neither pins Error Prone 2.41.0.

## Findings

- The rules_jvm_external repository cannot be named `maven`. The modules `protobuf` and
  `bazel_worker_java` also add to `maven`, and the build fails with `does not generate repository
  "maven"` (measured). The generator uses `use_maven`.
- The `maven` resolver requires a lock file. An empty `maven_install.json` starts it (read,
  `private/extensions/maven.bzl` lines 748 to 768 of rules_jvm_external 6.10, and its `README.md`
  line 1275). The generator creates the empty file when it is missing.
- `repo.maven.apache.org` answered `429 Too Many Requests` to the pin tool (measured). With
  `RJE_UNSAFE_CACHE=1`, the resolver reads the local Maven repository first, and the pin passed.
  With `RJE_ASSUME_PRESENT=1` added, the lock had 70 artifacts and 1 URL, and the build failed
  (measured).
- A later pin of the unchanged model, with `RJE_UNSAFE_CACHE=1`, wrote a lock with 1 artifact and
  exited 0 (measured). It logged `The POM for com.google.errorprone:error_prone_annotations:2.41.0
  is missing`. The cause is not known. Other probes share the local Maven repository (inferred
  candidate). The committed lock comes from the full pin of step 3.
- One `maven.install` holds one version per artifact. `use-core` and `use-gui` test with
  `junit-jupiter` 5.7.0, and TlaPlugin tests with 5.11.4. The generator keeps the version of the
  module it starts from. The `use-core` and `use-gui` tests would then run on 5.11.4 with
  `junit-vintage-engine` 5.7.0 (inferred, not run).
- `tools/effpom.py` cuts each execution configuration to 4000 characters (read, `effpom.py` line
  27). The `merge-grammar-files` configuration of `use-core` is longer, so `gen_bazel.py` parses the
  effective POM itself.
- The label `//:maven_install.json` needs a package at the root. The first committed generation had
  no root `BUILD.bazel`, and it built only because an empty file was in the worktree. The generator
  now writes the root `BUILD.bazel`.

## What stays open

- Parity of `use-core` and `use-gui`. That covers their classpaths, their JUnit 4 tests through the
  vintage engine, their `src/it/java` Failsafe tests, and their jars with `module-info.class`, which
  Bazel does not compile.
- The test runtime classpath. `parity.py` compares the javac classpath of the test library, not the
  classpath that the launcher runs.
- The content of the jar built by `use-gui_assembly`. Lombok and `org.eclipse.jdt.annotation` are
  provided dependencies, and nothing measured whether the jar holds them.
- Error Prone 2.41.0 through a custom `java_toolchain`, Checkstyle, and the JPMS check of
  `module-info.java`. The generator does not translate them.
- A pin that does not depend on the local Maven repository.
