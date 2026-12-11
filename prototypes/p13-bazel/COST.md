# P13 Bazel prototype: cost of the migration

This prototype builds the TLA+ plugin, use-core (with its ANTLR 3 parsers), use-gui and the steps check with Bazel. It then runs four experiments on the three guarantees: declared inputs, hermeticity, and granularity finer than the module. The branch is throwaway and is never merged. Each number below is one run on one machine with 4 cores, unless the line says otherwise.

## Versions

- Bazel 8.4.2, pinned in `.bazelversion` and run through Bazelisk from npm (`@bazel/bazelisk`).
- `rules_java` 9.9.0, `rules_jvm_external` 6.10 (Maven resolver), `rules_shell` 0.8.0.
- Compilation runs on the remote JDK 25 of `rules_java`, with `--java_language_version=21`. Bazel fetched it from `mirror.bazel.build` after the proxy refused `cdn.azul.com`. Test JVMs run on the local JDK 21 (`--java_runtime_version=local_jdk`).
- `tla2tools.jar` comes from `http_jar` with the URL and sha256 of `plugins/TlaPlugin/pom.xml`: `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.

Bazel 9.3.3 was tried first and dropped. `rules_jvm_external` 6.10 does not load under Bazel 9, because its `rules_android` dependency still uses the removed `CcInfo` symbol. `rules_jvm_external` 7.2 loads, but its `bazel_lib` dependency fetches a `bats-core` archive from github.com, which returned 403 through the proxy.

## Files

| File | Lines | Written by |
| --- | --- | --- |
| `.bazelversion` | 1 | hand |
| `.bazelrc` | 6 | hand |
| `MODULE.bazel` | 55 | hand |
| `MODULE.bazel.lock` | 387 | Bazel, on every build |
| `maven_install.json` | 1507 | `rules_jvm_external`: `RJE_MAX_THREADS=2 RULES_JVM_EXTERNAL_REPIN=1 bazel run @use_maven//:pin` |
| `BUILD.bazel` (root, empty) | 0 | hand |
| `use-core/BUILD.bazel` | 81 | hand |
| `use-gui/BUILD.bazel` | 47 | hand |
| `plugins/TlaPlugin/BUILD.bazel` | 105 | hand |
| `p2p/tla-plugin/BUILD.bazel` | 5 | hand |
| `.claude/skills/verify-tla-plugin/BUILD.bazel` | 5 | hand |
| `.claude/skills/verify-tla-plugin-steps/BUILD.bazel` | 26 | hand |
| `.claude/skills/verify-tla-plugin-steps/bazel_test.sh` | 17 | hand |
| `prototypes/p13-bazel/experiments/*` | 175 | hand, evidence only |

The hand-written build files total 348 lines. No `.bzl` file was needed.

## What the targets cover

- `//use-core:use_core` is one library of all main sources plus the ANTLR srcjar. Error Prone is off and warnings are off, as in Maven. `module-info.java` is left out, because Bazel compiles on the class path.
- `//use-gui:use_gui_deploy.jar` is the fat jar that a USE home holds as `lib/use-gui.jar`, with `Main-Class` and `Class-Path: ../lib/` as in Maven's `jar-with-dependencies`. Lombok runs in javac only, because it refuses to run under Turbine, Bazel's header compiler.
- Eight GUI dependencies of `use-gui/pom.xml` are left out: controlsfx, desktoppanefx-core, formsfx-core, validatorfx, ikonli-javafx, bootstrapfx-core, tilesfx and fxgl. No Java source or FXML file of use-gui references them, and use-gui compiles and runs the steps check without them. This also cut the requests that the pin step sends to Maven Central.
- `//plugins/TlaPlugin` has one library per package (`api`, `core`, `read`, `store`, `tlc`, `shell`) with the strict flags of the POM on Bazel's own Error Prone. The flags are `-Xlint:all -Werror` with `CheckReturnValue` and `UnusedVariable` as errors. `TlaPlugin_deploy.jar` holds only the plugin's classes and `useplugin.xml`, because `deploy_env` leaves USE out.
- `//plugins/TlaPlugin:store_test` and `:core_test` run the JUnit 5 tests of two packages through the console launcher. They pass: 40 tests in `core_test` and 9 in `store_test`. The arch, harness, model, read, shell, tlc and api tests are not ported.
- `//.claude/skills/verify-tla-plugin-steps:steps_test` runs `steps_check.py` on the first 20 bodies (240 cases) with no digest store. It passes on the jars that Bazel built from source.

## ANTLR generation

- Six `genrule`s, one per grammar, concatenate the `.gpart` files in the order of `use-core/pom.xml`. Each one turns CR LF into LF and ends every part with a newline, as Ant's `<concat fixlastline="true">` with `<fixcrlf eol="lf"/>` does.
- One `java_binary` wraps the ANTLR 3 tool, `org.antlr:antlr:3.5.3`, the version that `antlr3-maven-plugin` 3.5.3 runs.
- One `genrule` runs the tool on the six grammars and packs the 14 generated Java files into a srcjar with a fixed date (`jar --date=2000-01-01T00:00:02Z`).
- The ANTLR part is 50 lines of `use-core/BUILD.bazel` (lines 6 to 55). It needs no third-party rule set.

## How TLC runs

- One steps check of 20 bodies starts 45 TLC JVMs and 1 USE shell. The 45 runs are 1 AppCDS archive build, 20 batch runs and 24 single runs for failed asserts. Measured with a `java` wrapper on `PATH` that counts `tlc2.TLC` command lines.
- Bazel caches the whole steps check as one test action, keyed by the digests of every declared input. All 45 TLC runs rerun together, or none of them does.
- The full scope of 279 bodies would stay one action of about 40 minutes (the SKILL.md figure, not rerun). For Bazel to skip unchanged chunks, each chunk needs its own action that writes the generated spec, and each TLC run needs its own action. Bazel's action cache would then replace the digest store of `steps_check.py`.

## Wall times

One run each. Downloads come from a warm repository cache, so they are not in the cold numbers.

| Build | Command | Wall time | Evidence |
| --- | --- | --- | --- |
| Cold build of the plugin jar, `libuse_core.jar` and the use-gui fat jar | `bazel --output_user_root=<empty> build //plugins/TlaPlugin:TlaPlugin_deploy.jar //use-core:use_core //use-gui:use_gui_deploy.jar` | 60.4 s and 58.6 s, 133 actions | `evidence/exp4-reproducible-jars.txt` |
| Cold build and steps check | `bazel --output_user_root=<empty> test //.claude/skills/verify-tla-plugin-steps:steps_test` | 75.6 s, of which the test takes 24.2 s | `evidence/exp3-incremental-vs-full.txt`, step 3.5 |
| Warm no-op | `bazel test <steps_test> <store_test> <core_test>` | 0.2 s, 0 actions run | `evidence/exp2-change-outside.txt`, step 2.1 |
| Incremental, comment appended to `TlcRunner.java` | same | 0.4 s, 2 javac actions, no test rerun | step 2.2 |
| Incremental, new constant in `TlcRunner.java` | same | 22.9 s, of which the steps check takes 22.3 s | step 2.3 |
| Incremental, new constant in `SpecWriterTest.java` | same | 1.2 s, only `store_test` reruns | step 2.4 |

The first fetch of all external repositories took several minutes and four pin attempts, because Maven Central answered 429 to parallel requests. It was not timed.

## What remains for a real migration

| Item | Estimate | Basis |
| --- | --- | --- |
| Port the remaining TlaPlugin tests (arch, harness, model, read, shell, tlc, api), with the system properties of the POM as declared data | 1 day | inferred from the two ported packages |
| Port `plugins/TlaPlugin/checks`, `gate.sh`, the planted Error Prone and Checkstyle sources, DriftTest and Checkstyle | 1 day | inferred |
| Pin Error Prone 2.41.0 as in the POM. Bazel uses the Error Prone bundled in `java_tools`, so this needs a custom `java_toolchain` | 0.5 day | inferred |
| Port the use-core and use-gui tests (JUnit 4 through vintage, JUnit 5, ArchUnit, `src/it`) | 1 to 2 days | inferred from 582 and 307 main sources |
| Port ModelValidator and the other plugins, with Kodkod and the SAT solvers | 1 to 3 days | inferred |
| Port `use-assembly`, the distribution layout | 0.5 to 1 day | inferred |
| Split the steps check into one action per chunk and per TLC run, so that Bazel skips unchanged chunks | 1 to 2 days | inferred from the measured TLC count |
| Make the test runtime hermetic: a Python toolchain from `rules_python` instead of `python3` on `PATH`, and the toolchain JDK instead of `java` on `PATH` in `steps_check.py` and `Env.java` | 0.5 to 1 day | measured gap, inferred cost |
| Close the absolute-path gap of experiment 1 by `--sandbox_block_path` per sensitive folder or a working hermetic sandbox | 0.5 to 1 day | measured gap, inferred cost |
| Restore the JPMS checks that `module-info.java` gave, which the Bazel targets leave out | 0.5 day | measured gap, inferred cost |
| CI on GitHub Actions: Bazelisk, a repository cache and a disk cache, so that a reverted change does not rerun a test (step 2.3 settle shows the rerun without a disk cache) | 1 day | measured gap, inferred cost |
| A parity run: every verify skill against the Bazel jars, and a diff of the Bazel and Maven jars | 1 day | inferred |
| Lock file upkeep: repin on every dependency change, with retries for the 429 answers of Maven Central | 0.5 day | measured: four pin attempts |
| Drop Maven, or keep both builds and a check that they agree. The owner rule of 2026-12-11 treats each action kept outside Maven as a risk, so a dual build needs an owner decision | owner decision | owner rule of 2026-12-11 |

Total: about 10 to 15 days of work, inferred.
