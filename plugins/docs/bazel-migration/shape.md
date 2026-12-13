# Bazel build: production shape

Goal: the whole build of kapp667/use4llm moves from Maven to Bazel in one wave, with no dual
build. Every part the Maven model determines is generated, and no check is lost in silence.

Every unit of the migration, and every change to this shape, reads
`.claude/skills/bazel-reference/SKILL.md` first.

Invariant: every file Bazel or CI reads is generated from `build/model.toml` or is on the closed
list of section 4, and every tracked `*.java`, `*.py` and `*.sh` is a source of a Bazel target.
`bazel run //tools/buildgen -- check` enforces it on every PR.

Labels: **measured** = fetched or run in W4 (rules source at the pinned tag). **read** = handover
file and line. **unverified** = nobody checked it at the pinned version; the named check decides
it at W6, and a failing check replaces the mechanism, never the check.

Pinned: Bazel 8.4.2, rules_java 9.9.0, rules_jvm_external (RJE) 6.10.

## 1. Source of truth

| Item | Decision | Reason |
| --- | --- | --- |
| File | `build/model.toml`, parsed by `tomllib` on the hermetic Python | One hand-edited build input; TOML keeps comments for the people and tools that edit it |
| Parse | Once, at the boundary, into frozen records; an unknown key, a missing key or a wrong type exits 2 naming the key path | Closed schema; no re-validation inside the generator |
| Created | Once, at W6, by `bazel run //tools/buildgen -- import-pom` on every effective POM; the POMs are deleted in the same commit | Derived from Maven, not retyped; no dual build |
| Edited by | The owner and contributors, through a PR to `TLA+`, followed by `bazel run //tools/buildgen` | One owner per build fact |
| Upstream POM change | See the intake contract below | A dropped upstream POM change must fail a check |

Schema (every key required unless marked `?`):

```toml
[bazel]        version = "8.4.2"; rules_java = "9.9.0"; rules_jvm_external = "6.10"; rules_python = "2.5.1"; rules_pkg = "<pin>"
[java]         release = 21; jdk = "remotejdk_21"; errorprone = "2.41.0"; lombok = "1.18.42"
[[resolution]] name = "m2_<set>"                      # never "maven" (read: inventory.md, RJE trap)
               licenses = { "g:a" = "<license>" }                  # from each artifact's POM, with use-assembly's license merges
               repositories = ["https://repo1.maven.org/maven2"]
               artifacts = ["g:a[:packaging[:classifier]]:v", ...]   # Maven's resolved closure, transitive included
[[download]]   name; url; sha256; kind = "file" | "archive"          # tla2tools.jar (URL kept), USE release, the oracle's upstream archive (useocl/use at af444c4, sha256, never `git archive`), shellcheck, ruff, actionlint, lychee
[[module]]     path = "use-core"; coords = "g:a"; resolution = "m2_<set>"
               deps = [{ dep = "//use-core" | "g:a", scope = "compile|provided|runtime|test|system", jar? = "<path>", exclusions? = ["g:a" | "*:*"] }]   # exclusions from the POM, passed to RJE's per-artifact `exclusions`
               classpath = { runtime = ["g:a:v"], test = ["g:a:v"] }   # Maven's resolved classpaths at import; `module_policy` (b) compares both ways
               javac = { errorprone = bool, ep_flags = [str], lint_werror = bool, processors = ["g:a"] }
               sources = { main = [glob], test = [glob], it = [glob], resources = [glob], antlr3? = [path] }   # grammar parts in order
               tests = { unit = SUITE, it = SUITE }                    # SUITE from Surefire (unit) and Failsafe (it), below
               allowed_skips? = ["<class>#<method>"]                  # skips in the frozen Maven reports; any other skip fails the suite
               jpms = bool                                            # module-info.java present
               checkstyle? = "<config path>"
               inputs? = [glob]                                       # files outside the module its tests read; replaces ci/check-map.tsv
               use_home = bool                                        # ITs read the unpacked release tree
               bundle_lib = bool                                      # plugin jar merges its `system` jars (ModelValidator `bundle-trunk-lib`)
               # SUITE = { includes = [glob], excludes = [glob], workdir = "<module-relative path>",
               #           sysprops = { name = "<value> | <label>" }, jvm_args = [str] }
               # from `includes`, `excludes`, `workingDirectory`, `systemPropertyVariables`, `argLine`;
               # a value naming a build input becomes a data dep passed as `$TEST_SRCDIR/$(rlocationpath <label>)`
               # (https://bazel.build/versions/8.4.2/reference/be/make-variables); a value naming the
               # repository root is refused; a path under `target/`, `java.io.tmpdir` and the prefs root
               # becomes `$TEST_TMPDIR`
[[gate]]       name; carrier = "<label or tag>"; level = "pr|full|weekly|release"; decision = "<protocol-log ts>" | ""
[release]      version = "<POM version>"; layout = [{ from = "<label>", to = "<zip path>" }]; natives = "linux"   # the version names the zip and jars; nothing is stamped
```

Upstream intake contract:

| Step | Contract | Refusal |
| --- | --- | --- |
| `git cherry-pick -x` meets a commit that touches an upstream `pom.xml` that the fork deleted | modify/delete conflict; `ci/upstream-intake.sh pick` keeps the file deleted and runs `bazel run --config=ci //tools/buildgen -- import-pom <pom path> <upstream blob>` | The intake never passes `-X` or an auto-resolve for `**/pom.xml` |
| `import-pom <pom path> <blob>` | Maps the diff between the blob in `[upstream_pom]` and the new blob onto the `scope` and `optional` keys of a dependency the module lists, edits `build/model.toml` in place, sets the table row, reruns the generator. A change of a version or of exclusions needs the pin, so it exits 2 | Exit 2 naming each XPath outside its closed mapping list, with the model unchanged; the intake PR opens red |
| `//ci:upstream_pom_sync` (`bazel run`, reads git, PR) | For each commit with `(cherry picked from X)` whose upstream diff touches a `pom.xml`, the `[upstream_pom]` row of that path equals its blob at X | Fails otherwise; planted fault: resolve with `git rm pom.xml` and drop the change |
| `upstream-watch` (weekly) | Prints a section `## Upstream POMs` with one line per `[upstream_pom]` row, `same` or `differs`, against upstream main | none |

## 2. The generator

```
//tools/buildgen:buildgen   py_binary, hermetic Python, standard library only
  bazel run //tools/buildgen                      -> write every generated file, then the pin of each stale lock and `MODULE.bazel.lock`; exit 0 | 2
  bazel run //tools/buildgen -- check             -> write into a temp tree from `git archive HEAD`, diff, audit; exit 0 | 1, one line per finding
  bazel run //tools/buildgen -- import-pom <pom path> <blob>
//tools/buildgen:golden_test  py_test   three fixture models, one per module kind
```

Generated files, byte for byte, first line `# GENERATED by //tools/buildgen from build/model.toml. Do not edit.`:

| Path | Content | From |
| --- | --- | --- |
| `.bazelversion` | `[bazel].version` | `[bazel]` |
| `MODULE.bazel` | `bazel_dep` pins; JDK and Python toolchain registration; `register_toolchains` for the section 5 Java toolchain; one `maven.install` per `[[resolution]]` with `lock_file`, `version_conflict_policy = "pinned"`, `duplicate_version_warning = "error"`, `fail_if_repin_required = True`, `fail_on_missing_checksum = True`, and `known_contributing_modules` set to the root module only, so no `bazel_dep` adds artifacts to an `m2_<set>` hub (https://raw.githubusercontent.com/bazel-contrib/rules_jvm_external/6.10/docs/bzlmod.md); one `http_file`/`http_archive` per `[[download]]` | `[bazel]`, `[java]`, `[[resolution]]`, `[[download]]` |
| `<module path>/BUILD.bazel`, one per `[[module]]` | The section 3 targets, with every expected value passed as an attribute of `module_policy` (no Starlark copy of the model) | `[[module]]`, `[[gate]]` |
| `plugins/ModelValidator/trunk/lib/BUILD.bazel` | 7 `java_import` | `deps` of scope `system` |
| `prototypes/use-to-tla/ci/BUILD.bazel` | One `tlc_chunk` per row of `build/chunks.tsv`, gate tag from `[[gate]]` | `build/chunks.tsv`, `[[gate]]` |
| `build/generated/expected.json` | Per module: EP version and flags, javacopts, processors; per resolution: requested coordinates | `[[module]]`, `[[resolution]]` |
| `build/generated/THIRD-PARTY.txt` | license-maven-plugin's list: compile and runtime artifacts, `org.tzi.use` left out | `[[resolution]].licenses`, `deps` |
| `.gitattributes` block | `linguist-generated` for the paths above | the output list |

Generator refusals (exit 2, one line each): a coordinate with no version; a `//` dep naming no
module; two modules in one folder; an `inputs` or `sources` glob that matches no file; a
`[[gate]]` carrier that names no target or tag; a module with `jpms = true` and no
`module-info.java`; a test class that both `tests.unit` and `tests.it` select; a `sysprops` value naming the repository root.

`check` audit (on top of the byte diff):

| Audit rule | Refuses | Planted fault |
| --- | --- | --- |
| Generated set = set of tracked files carrying the GENERATED header | A hand-edited or stale generated file; a hand copy carrying the header | One generated `BUILD.bazel` edited by hand |
| Every `BUILD`, `BUILD.bazel`, `*.bzl`, `MODULE.bazel`, `MODULE.bazel.lock`, `*_install.json`, `WORKSPACE*`, `.bazelrc`, `.bazelversion` is generated or on the section 4 list | A hand-written BUILD file or rule in a new folder | A hand-written `java_library` in a new package |
| Every tracked `*.java`, `*.py`, `*.sh` is in `kind("source file", deps(//...))` or under an exempt fixture path of section 4 | A test class or script outside every target | `ci/foo.sh` with no target; `*Test.java` outside `sources.test` |
| No `pom.xml`, `mvnw*`, `.mvn/`, Gazelle file | Dual build (E1) | `pom.xml` re-added |
| No file names `kapp667/use4llm-plugins` | E11; required from the W6 download rewrite on (owner row 17:10) | One URL re-added |

unverified: `bazel query 'kind("source file", deps(//...))'` lists every source the audit needs.
Decided at W6 by the planted `*Test.java` row above.

## 3. Target layout (per `[[module]]`, all generated)

| Target | Rule | Tags | Notes |
| --- | --- | --- | --- |
| `//<m>:<m>` | `java_library` | none | Main sources, resources, compile and provided deps; the shipped jar. When `jpms`, the `module-info.class` that `module_policy` (a) compiles is a resource with `resource_strip_prefix` set to its output folder, so it lands at the jar root (https://bazel.build/versions/8.4.2/reference/be/java). unverified, probe at W6: `release_entries_test` |
| `//<m>:provided` | `java_library(neverlink = True, exports = [...])` | none | Provided deps of this module only; RJE's hub-wide `neverlink` amend is not used |
| `//<m>:<m>_antlr` | `antlr3_srcjar` | none | use-core only |
| `//<m>:policy` | `module_policy` | none | Validation output of `//<m>:<m>`; runs on every build |
| `//<m>:test_lib` | `java_library(testonly)` | none | `sources.test` and `sources.it` |
| `//<m>:unit_<Class>` | `junit5_test`, one per class | `gate-pr` | Each class that `tests.unit` selects; `//<m>:unit` is a `test_suite` over them |
| `//<m>:it_<Class>` | `junit5_test`, one per class | `gate-<level>` from `[[gate]]` | Each class that `tests.it` selects; data `//use-assembly:use_home` when `use_home`, and `inputs`; `//<m>:it` is a `test_suite` over them |
| `//plugins/ModelValidator/trunk/lib:*` | `java_import` x7 | none | Owner row 16:05:01 |
| `//<m>:plugin_jar` | `java_binary`, `_deploy.jar` | none | When `bundle_lib`: `//<m>:<m>` plus its `system` jars; `use_home` takes it. unverified: provided deps stay out; decided at W6 by `release_entries_test` |
| `//plugins/TlaPlugin:gate_test` | `sh_test` of `gate.sh` | `gate-pr` | The planted Error Prone and Checkstyle sources, with the toolchain's javac and the locked jars as data |
| `//use-assembly:use_home` | `use_home` | none | The USE home tree ITs and the zip read |
| `//use-assembly:release_zip` | `pkg_zip` over `use_home` | `release` | Linux natives only (owner row 16:40) |
| `//use-assembly:release_entries_test` | `py_test` (`entry-lists.py`) | `gate-pr` | Entries of the four jars and the zip = `build/baseline/entries/` (4.14); `THIRD-PARTY.txt` in the zip = the generated one |
| `//prototypes/use-to-tla/ci:chunk_<i>` | `tlc_chunk` | `gate-pr` or `gate-full` | Two actions per chunk |
| `//prototypes/use-to-tla/ci:chunk_coverage_test` | `py_test` | `gate-pr` | C3 |
| `//prototypes/use-to-tla:tla_ci_test` | `sh_test` of `tla-ci.sh`, `http_file` inputs | `gate-pr` | The `tla-prototype` job |
| `//build/probe:undeclared_read_test` | `sh_test` | `gate-pr` | Reads two tracked files by absolute path: one no target declares, one in its `data`. Passes iff the first read fails with "No such file" and the second succeeds; any other failure fails it |
| `//build:lock_complete_test` | `py_test` (`lock-complete.py`) | `gate-pr` | Lock = requested, both ways, every URL https |
| `//build:ep_aquery` | `py_binary` | none | `ep-version.sh`; `bazel run` on the aquery jsonproto of the same CI run, so no cache serves an old result |
| `//ci:<check>` | `sh_test` / `py_test` | `gate-pr` | The `light` checks that read files |
| `//ci:<git check>` | `py_binary` | none | Role split, TLA+ base, hygiene, verification sync, `upstream_pom_sync`: read git, run with `bazel run` |
| `//ci:gate_levels_test`, `//ci:workflow_shape_test` | `py_test` | `gate-pr` | Section 7 |
| `//build/faults:all` | `sh_binary` (`planted-fault.sh`) | none | Visible faults only; run by `full.yml` |

Granularity: one library per module. The documented rule is one `java_library` per directory
(https://bazel.build/versions/8.4.2/docs/bazel-and-java), but package targets give 19 cycles over
15 targets (read: inventory.md). One test target per test class, as `java_test` takes one
`test_class` (https://bazel.build/versions/8.4.2/reference/be/java), so a change reruns only the
classes whose inputs changed. Every test target carries exactly one `gate-*`
tag; `manual` is never generated.

## 4. Closed list of hand-written files

A new row needs a planted-fault test, and the audit checks that the test target exists.

| # | Path | Contract | Refuses | Planted fault its test shows failing |
| --- | --- | --- | --- | --- |
| 4.1 | `build/rules/antlr.bzl`: `antlr3_srcjar(name, parts, package)` | Concatenates the `.gpart` files in model order, runs ANTLR 3.5.3 from the lock, outputs one srcjar | Empty `parts`; a missing part; a generated class outside `package` | A `.gpart` dropped: use-core's `unit` fails |
| 4.2 | `build/rules/policy.bzl`: `module_policy(name, lib, test_lib, jpms_srcs, module_deps, runtime_classpath, test_classpath, checkstyle_config)` | Three validation actions: (a) javac on the module path, built from `JavaInfo.compile_jars` of `module_deps`, never a hand list, output `module-info.class`; (b) the runtime classpath of `lib` equals `classpath.runtime` and that of `test_lib` equals `classpath.test`, both ways, each coordinate at its version: a missing or extra jar fails, a provided coordinate of this module or of a module it depends on is off `lib`'s runtime classpath, and `test_lib` keeps it as Maven's test classpath does; (c) Checkstyle with the config | Any action failing; `jpms_srcs` with no `module-info.java` | (a) an `exports` line removed from use-core while use-gui uses the package; (b) Lombok on TlaPlugin's runtime classpath, junit-jupiter 5.11.4 on use-core's test classpath, the `*:*` exclusion of assembly-checks removed; (c) one Checkstyle violation in TlaPlugin |
| 4.3 | `build/rules/junit.bzl`: `junit5_test(name, test_lib, test_class, module_dir, workdir, sysprops, data, jvm_flags, allowed_skips)` | JUnit Platform ConsoleLauncher with `test_lib`'s runtime classpath on `-cp`, `--select-class=<test_class>`, `--fail-if-no-tests` (exit status 2 when no test is found: https://docs.junit.org/5.11.4/user-guide/, section 4.3); working folder = `workdir` under `$TEST_SRCDIR`, never `-Duser.dir`, because a ModelValidator test opens `test/...` relative to `trunk`; `sysprops` and `jvm_args` as JVM flags; `--reports-dir` XML copied to `$XML_OUTPUT_FILE` | Zero tests discovered; a skipped test not in `allowed_skips` | A test class with every test method removed; a TlaPlugin `it` class given a `unit` target; an `assumeTrue(false)` test not on the list; an empty class tree makes the ArchUnit test fail, never pass |
| 4.4 | `build/rules/use_home.bzl`: `use_home(name, gui, plugins, lib, natives)` | One tree artifact with the USE home layout; the only owner of that layout | A plugin that is not a model `java_library` or `plugin_jar`; two inputs on one path | The TLA+ plugin jar left out: TlaPlugin `it` fails |
| 4.5 | `build/rules/tlc.bzl`: `tlc_chunk(name, plugin, chunk)` | Action 1 writes the chunk's specs with the plugin jar; action 2 runs TLC on those specs only | none | A TLC action listing the plugin jar reruns after a plugin-only change (`ci-runs.sh` cache-hit count) |
| 4.6 | `build/java/BUILD.bazel` | Section 5 toolchain, the Error Prone `java_plugin`, the `java_package_configuration`s `ep_on`, `ep_off`, `lint_werror` | none | Section 6 rows Error Prone, lint, Lombok |
| 4.7 | `tools/buildgen/` | The generator and its golden fixtures (exempt fixture path) | Section 2 | An unknown key in a fixture model exits 2; a hand-edited fixture BUILD fails `check` |
| 4.8 | `build/probe/BUILD.bazel` | The undeclared-read probe | none | The probe passing with the sandbox off; the declared file dropped from `data` |
| 4.9 | `.bazelrc` | Section 5 flag table, one reason comment per flag | none | `workflow_shape_test`: a required flag removed; `--norun_validations` added |
| 4.10 | `.github/workflows/{pr,full,release,upstream-intake,upstream-watch}.yml` | GitHub glue; every build step is `bazel test`, `bazel build` or `bazel run` | none | `workflow_shape_test` (section 7) |
| 4.11 | `ci/outside-bazel.tsv` | Every CI step that is not a Bazel command, with `reason` and `measured` | none | `workflow_shape_test`: an unlisted `run:` line |
| 4.12 | `build/chunks.tsv`, `build/model.toml` | Inputs of the generator | Section 2 refusals | Section 2 |
| 4.13 | `plugins/TlaPlugin/gate.sh` | Compiles the planted sources with the build's javac, Error Prone and Checkstyle jars, passes iff each fails | none | A planted source that compiles: `gate_test` fails |
| 4.14 | `build/baseline/entries/*.txt` | Entry lists of the four jars and the zip, captured from the last Maven build at W6 before the POMs go; a change to a shipped entry edits the list in the same PR | none | `module-info.class` left out of use-core.jar; Lombok in the zip |
| 4.15 | `MODULE.bazel.lock`, `<resolution>_install.json` | Written by Bazel and by the RJE pin when `bazel run //tools/buildgen` runs; never edited by hand | `--lockfile_mode=error` (https://bazel.build/versions/8.4.2/external/lockfile); `fail_if_repin_required`; `lock_complete_test` | `MODULE.bazel` changed with `MODULE.bazel.lock` left stale; one lock entry edited by hand |

Five Starlark rules (4.1 to 4.5), no macro, no aspect.

## 5. Toolchains

| Tool | Mechanism | Host stops being an input because | Status |
| --- | --- | --- | --- |
| Java 21 | `default_java_toolchain(configuration = VANILLA_TOOLCHAIN_CONFIGURATION, source_version = "21", target_version = "21", java_runtime = "@rules_java//toolchains:remotejdk_21", forcibly_disable_header_compilation = True, package_configuration = [ep_on, lint_werror], jvm_opts = the 10 --add-exports of .mvn/jvm.config)`; registered in `MODULE.bazel`; `.bazelrc` `--java_runtime_version`, `--tool_java_runtime_version`, `--java_language_version`, `--tool_java_language_version`. The toolchain is selected only when `source_version` matches `--java_language_version` (https://bazel.build/versions/8.4.2/docs/bazel-and-java) | The CI container has no `java` | measured: `VANILLA_TOOLCHAIN_CONFIGURATION` sets `java_runtime = None` (rules_java 9.9.0 `default_java_toolchain.bzl:124`), so it is set here; `forcibly_disable_header_compilation` (`java_toolchain.bzl:349`) and `package_configuration` (`:525`) exist |
| Why vanilla | The default JavaBuilder embeds Error Prone 2.50.0 (read: inventory.md, Error Prone trap); VanillaJavaBuilder runs the JDK's javac, so the plugin is the only Error Prone | none | read |
| Error Prone 2.41.0 | `java_plugin(name = "errorprone")` on `error_prone_core:2.41.0` from the lock; `ep_on` carries `-XDcompilePolicy=simple`, `--should-stop=ifError=FLOW` and `-Xplugin:ErrorProne <flags>` as one argument; default on, a package leaves only through `ep_off`, which the generator writes from `javac.errorprone = false` | none | settled by source: `package_configuration` appends its `javacopts` for matching labels (https://raw.githubusercontent.com/bazelbuild/rules_java/9.9.0/java/private/java_common_internal.bzl, lines 53-55); a `java_plugin` with no `processor_class` puts its jars on the processor path (https://raw.githubusercontent.com/bazelbuild/rules_java/9.9.0/java/common/rules/java_plugin.bzl, lines 37-46); VanillaJavaBuilder passes the javacopts to javac and sets the processor path (https://raw.githubusercontent.com/bazelbuild/bazel/8.4.2/src/java_tools/buildjar/java/com/google/devtools/build/buildjar/VanillaJavaBuilder.java, lines 179-181 and 273-274). It drops only options that start with `-Xep` or `-Werror:` (https://raw.githubusercontent.com/bazelbuild/bazel/8.4.2/src/java_tools/buildjar/java/com/google/devtools/build/buildjar/javac/JavacOptions.java, lines 82-84), so the Error Prone flags stay inside the one `-Xplugin:ErrorProne` argument. `gate_test` and `ep_aquery` check it on every PR |
| Lombok 1.18.42 | `java_plugin` from `javac.processors`; header compilation off on the toolchain | none | unverified: callers in other modules compile. Decided at W6 by `lombok-callers.sh` (hidden caller patch) |
| Python 3.12 | rules_python hermetic toolchain, `bootstrap_impl=script`; every `*.py` is a `py_binary`/`py_test` (audit) | The CI container has no `python3` | unverified: `bootstrap_impl=script` starts no host `python3`. Decided at W6 by the first container run |
| ANTLR 3.5.3, Checkstyle 10.21.1, JUnit ConsoleLauncher, TLC | Lock coordinates or `[[download]]` with sha256 | none | documented: `--fail-if-no-tests` exits with status 2 when no test is found, in JUnit 5.7.0 and 5.11.4 (https://docs.junit.org/5.11.4/user-guide/, section 4.3) |
| Linters | shellcheck, ruff, actionlint, lychee as `[[download]]` binaries | No pip, no host binary | none |
| bash, coreutils, git | Host `/usr`, `/bin`, mounted read-only by the hermetic sandbox | Accepted: the sandbox needs them (read: inventory.md, sandbox trap) | read |

`.bazelrc` flags, each with its reason (inventory.md: "W4 names every global flag with its reason"):

| Flag | Config | Reason |
| --- | --- | --- |
| `--java_runtime_version=remotejdk_21`, `--tool_java_runtime_version=remotejdk_21` | common | Host JDK leaves the graph (C2) |
| `--java_language_version=21`, `--tool_java_language_version=21` | common | Selects the section 5 toolchain, whose `source_version` is 21. Without them the rules_java default toolchain, with its own Error Prone, can win (https://bazel.build/versions/8.4.2/docs/bazel-and-java) |
| `--check_direct_dependencies=error` | common | A `bazel_dep` is a minimum. A dependency that asks for a newer rules_java or RJE fails the build instead of moving the pin (https://bazel.build/versions/8.4.2/external/module) |
| `--flaky_test_attempts=1` | common | A test marked `flaky` gets three attempts by default. One attempt keeps a flaky failure visible (https://bazel.build/versions/8.4.2/reference/command-line-reference) |
| `--@rules_python//python/config_settings:bootstrap_impl=script` | common | Host `python3` leaves the graph (C2) |
| `--repo_env=RULES_PYTHON_PYCACHE_DIR=/dev/null` | common | The interpreter's repository rule links each `__pycache__` to `/dev/null`. Unset, it writes `/tmp/rules_python_pycache`, which `ci/writes-outside.sh` rejects (https://github.com/bazel-contrib/rules_python/blob/2.2.0/python/private/python_repository.bzl#L65-L69) |
| `--enable_platform_specific_config` | common | Loads `common:linux` |
| `--experimental_use_hermetic_linux_sandbox`, `--sandbox_add_mount_pair` for `/usr /bin /lib /lib64 /etc /proc` | linux | C4; `java` exits 127 on `libjli.so` without the mounts (read: inventory.md). Each action gets its own empty `/tmp`: `--incompatible_sandbox_hermetic_tmp` defaults to true in 8.4.2 (https://bazel.build/versions/8.4.2/reference/command-line-reference) |
| `--spawn_strategy=linux-sandbox` | linux | Every action runs in the linux-sandbox or fails. The default list `remote,worker,sandboxed,local` lets a worker read the source tree (read: inventory.md) and falls back to the processwrapper sandbox without an error (https://bazel.build/versions/8.4.2/docs/sandboxing) |
| `--disk_cache`, `--repository_cache` | ci | C1 |
| `--lockfile_mode=error` | ci | The default `update` rewrites a stale `MODULE.bazel.lock` and never fails (https://bazel.build/versions/8.4.2/external/lockfile) |
| `--experimental_disk_cache_gc_max_size=3G` | ci | GitHub's 10 GB cache limit. Collection runs only after the server idles 5 minutes (https://bazel.build/versions/8.4.2/remote/caching), so the cache step measures the folder before the save and fails above 3 GB |
| Header compilation off (toolchain attribute, not a flag) | toolchain | Lombok refuses Turbine (read: inventory.md); global by nature, cost measured by `noop-build.sh` and the cold build time at W7 |

## 6. Checks Bazel would drop in silence

| Check | Mechanism | Target / level | Planted fault |
| --- | --- | --- | --- |
| JPMS module check | `module_policy` (a) | every build of use-core, use-gui; PR | `exports` removed in use-core while use-gui uses the package |
| Error Prone 2.41.0, version and flags | Toolchain `ep_on`; `ep_aquery` compares each `Javac` action of `bazel aquery --config=ci --include_param_files --output=jsonproto 'mnemonic(Javac, //...)'` with `expected.json`, refuses any `error_prone_core` other than 2.41.0, and fails when an `ep_on` action carries no `-Xplugin:ErrorProne`. Without `--include_param_files`, the params file contents are absent (https://bazel.build/versions/8.4.2/query/aquery) | `gate_test`, `ep_aquery`; PR | Planted Error Prone source compiles; a module moved to `ep_off`; the default JavaBuilder restored (2.50.0) |
| `-Xlint:all -Werror` | `lint_werror` package configuration | every build; PR | A raw-type warning in TlaPlugin compiles |
| Lombok callers | Header compilation off | every build; PR | Hidden caller patch (`lombok-callers.sh`, decision row 17:41), run at W7 |
| Checkstyle | `module_policy` (c) on main sources; `gate_test` on the planted sources | PR | One violation in TlaPlugin; the planted Checkstyle source passes |
| ArchUnit | Inside the `junit5_test` of the ArchUnit class, on `test_lib`'s runtime classpath | `//plugins/TlaPlugin:unit`; PR | An `api` class importing `core`; an empty class tree |
| Provided scope | Per-module `:provided` neverlink wrapper; `module_policy` (b); `release_entries_test` | PR | Lombok on TlaPlugin's runtime classpath; Lombok in the zip. Settled by source: a `neverlink` target has empty `transitive_runtime_jars`, exports included (https://raw.githubusercontent.com/bazelbuild/rules_java/9.9.0/java/private/java_info.bzl, lines 485-489) |
| Lock completeness | RJE `fail_if_repin_required` (measured: `maven.bzl:93`); `lock_complete_test`; `--lockfile_mode=error` for `MODULE.bazel.lock` | PR | A coordinate missing from a lock; a `file://` URL; a lock pinned under HTTP 429 |
| Version skew | One `maven.install` per resolution set, `version_conflict_policy = "pinned"`, `duplicate_version_warning = "error"` (measured: `maven.bzl:109`, `:79`); `module_policy` (b) | PR | use-core tests resolved from the 5.11.4 set. Documented: "pinned" chooses the user's version unconditionally, and the model lists the whole closure (https://raw.githubusercontent.com/bazel-contrib/rules_jvm_external/6.10/docs/api.md) |
| Test left out | Audit; `--fail-if-no-tests`; generated `tests` globs; `allowed_skips` | PR | A test file outside `sources.test`; an empty suite; an unlisted skip |
| Gate skipped | `gate_levels_test`, `workflow_shape_test` (section 7) | PR | A test re-tagged `gate-full` with no decision row; `--norun_validations` in a workflow |
| Every gate fails on its fault, end to end | `//build/faults:all` runs `planted-fault.sh` per visible patch in `build/faults/` on a `git archive` export with its own output root | `full` (owner decision) | Each visible fault above; the run fails if one passes |

The PR level proves the wiring (validations, `gate_test`, aquery). The `full` level proves the
visible faults end to end. The hidden patches of decision row 17:41 stay outside the repository
and run at W7 only, with `planted-fault.sh` on an export; no CI level carries them.

## 7. Gate map

Levels: `pr` (pr.yml), `full` (full.yml: push to `TLA+` and the nightly cron), `weekly`,
`release` (tag push). PR selection: `bazel test //... --config=ci --test_tag_filters=gate-pr`
with the restored disk cache. A test whose inputs did not change is a cache hit, so the graph
selects (owner row 16:05).

| Gate today | Level today | Carrier in Bazel | Level after |
| --- | --- | --- | --- |
| `changes`: Test the selector, Select the checks, Select the incremental check | PR | Retired with `select-checks.sh` and `check-map.tsv`; `inputs` and the cache replace them | none (owner decision 2) |
| `light`: hygiene, role split, TLA+ base, verification sync | PR | `bazel run //ci:<x>` (git ranges) | PR |
| `light`: pstack extends, intake tests, lint CI scripts, lint workflows, links, hooks, plugin run records, missing ModelValidator jar refusal | PR | `//ci:*` tests, `gate-pr` | PR |
| `light`: test of the build-writes and report checks | PR | Retired with the two checks it tests; replaced as below | PR |
| `light`: every CI action outside Maven listed | PR | `workflow_shape_test` over `ci/outside-bazel.tsv` | PR |
| `light`: reactor builds every POM | PR | buildgen `check` audit | PR |
| `maven`: `-P checks,oracle verify` of selected modules | PR | `bazel test //... --config=ci --test_tag_filters=gate-pr` | PR |
| `maven`: steps store of passed chunks | PR | Disk cache of `tlc_chunk` actions | PR |
| `maven`: build wrote nothing outside `target/` | PR | Sandbox for actions; `writes-outside` (outside step) snapshots the working tree, `~/.java` and `/tmp` before the first and after the last Bazel command, `bazel run` included, and fails on any new entry outside Bazel's output tree. Planted fault: a `//ci:<git check>` that writes a file in `/tmp` | PR |
| `maven`: every test class wrote a report | PR | Audit + `--fail-if-no-tests` | PR |
| `maven`: use-core skips only unchanged work | PR | `noop-build.sh`: a second `bazel build //...` runs 0 actions (outside step) | PR |
| `maven`: upload Failsafe reports, translation oracle | PR | Upload of `bazel-testlogs` (outside step) | PR |
| TlaPlugin `gate.sh` | PR | `//plugins/TlaPlugin:gate_test` | PR |
| `tla-prototype` | PR | `//prototypes/use-to-tla:tla_ci_test`, `http_file` downloads | PR |
| `verdict`: a needed job failed; each module with ITs ran them | PR | `verdict` job; `gate_levels_test` requires an `it` target per module with `sources.it` | PR |
| `full.yml`: full build, every steps chunk, report issue | push to `TLA+`, nightly | `bazel test //... --config=ci --test_tag_filters=gate-pr,gate-full` (`--nocache_test_results` on the cron run only), `//build/faults:all`, `reproducible.sh` (section 8); issue step outside | push, nightly |
| `maven4-compat.yml` | push to `TLA+` | Retired: its subject is gone with E1; a `retired` row in `[[gate]]` | none (owner decision 1) |
| `release.yml` | tag push | Linux container: `bazel test //...`, `bazel build --config=ci //use-assembly:release_zip`, `reproducible.sh` on the release zip (section 8); release and issue steps outside | tag push |
| `upstream-intake`, `upstream-watch` | weekly | Same workflows; `import-pom` and `bazel test //... --config=ci` inside | weekly |

Checks of the map:

| Test | Passes iff | Planted fault |
| --- | --- | --- |
| `//ci:gate_levels_test` | Every test target has exactly one `gate-*` tag; no `manual`; every `[[gate]]` whose level is not `pr` cites a `decision` ts present in `tla-protocol-log.tsv`; every module with `sources.it` has an `it` target | A test re-tagged `gate-full` with no decision row |
| `//ci:workflow_shape_test` | pr.yml runs `--test_tag_filters=gate-pr`, full.yml `gate-pr,gate-full`, release.yml all; every Bazel job has `container: ubuntu:24.04@sha256:<pin>` with `--privileged`; no `--norun_validations`, no other tag filter; `.bazelrc` holds every row of the section 5 table; every non-Bazel `run:` line is in `ci/outside-bazel.tsv` with `reason` and `measured` | The tag filter removed from full.yml; `run: python3 ci/foo.py`; the container line removed |

CI steps outside Bazel (`ci/outside-bazel.tsv`):

| Step | Reason |
| --- | --- |
| checkout, cache restore and save, bazelisk bootstrap (sha256), artifact upload | Runner work before or after Bazel |
| aquery dump with `--include_param_files`, then `bazel run //build:ep_aquery` | Needs `bazel aquery`; a test cannot start Bazel |
| `noop-build.sh`, `reproducible.sh` | Judge two Bazel invocations |
| `writes-outside` | Judges the working tree, `~/.java` and `/tmp` around every Bazel command |
| Issue, release, PR, push steps | GitHub API or git work |

## 8. CI

| Item | Decision | Reason |
| --- | --- | --- |
| Cache | `actions/cache` of `--disk_cache` and `--repository_cache` under one path; key `bazel-<os>-<container digest>-<hash of MODULE.bazel, locks, .bazelrc>-<run id>`, restored by prefix, saved by every run | C1; a revert reruns TLC without a kept cache (read: inventory.md, action cache trap). Bazel does not track host tools under `/usr` and `/bin` in action keys, so the key carries the container digest (https://bazel.build/versions/8.4.2/remote/caching) |
| Sandbox | `--config=ci` with `common:linux` of section 5 | C4 |
| Runner | `ubuntu-24.04` host, job `container: ubuntu:24.04@sha256:<pin>`, `options: --privileged`; bazelisk, bash, coreutils, git only | C2 on every run. unverified: the linux-sandbox runs in a privileged container job; decided at W6 by `undeclared_read_test` in CI. Fallback: host runner plus `toolchains-only.sh` as a PR step, with the absolute-path hole stated |
| Jobs, pr.yml | `ci` (`bazel run //tools/buildgen -- check`, git checks, `bazel test`, outside steps), `verdict` | `changes`, `light`, `maven`, `tla-prototype` merge into one Bazel job |
| Release | Linux container, `--config=ci`, Linux JavaFX natives. The version comes from `[release].version`, so there is no `--stamp` and no `--workspace_status_command` | Owner row 16:40. `--stamp` stamps only rules with a `stamp` attribute, from status keys (https://bazel.build/versions/8.4.2/docs/user-manual) |
| Reproducibility | `reproducible.sh` builds both exports with `--config=ci`, `--disk_cache` set to a new empty folder per build, and no remote cache; only the repository cache, keyed by download sha256, is shared | A cache hit would make the two builds identical by construction. An empty `--disk_cache=` is documented for `--repository_cache` only (https://bazel.build/versions/8.4.2/reference/command-line-reference) |
| C1 evidence | `ci-runs.sh` reads the second run's summary for disk cache hits on `tlc_chunk` | C1 |

## 9. Traceability

| Exit or check | Enforced by | Level |
| --- | --- | --- |
| E1 no POM, wrapper or `.mvn`; no script calls Maven | buildgen audit; `workflow_shape_test` (no `mvn`); `no-maven.sh` at W7 | PR |
| E2 generator reproduces every file | buildgen `check` (`generated-fresh.sh`) | PR |
| E3 every Maven test case, same verdict | `test-parity.py` at W7 against the frozen Maven reports; then audit + `--fail-if-no-tests` | W7, then PR |
| E3 every gate fails on its fault | `gate_test`; `//build/faults:all` (`planted-fault.sh`, visible); hidden patches at W7 | PR; full; W7 |
| E4 jar and zip entry lists | `entry-lists.py` against the Maven base at W7; then `release_entries_test` against `build/baseline/entries/` | W7, then PR |
| E5 undeclared read fails | `undeclared_read_test` (`undeclared-read.sh`) | PR |
| E5 cold builds identical | `reproducible.sh` | full, release |
| E5 no-op build runs 0 actions | `noop-build.sh` | PR |
| E6 verdict, nightly, release dry run green | `ci-runs.sh` | W7 |
| C1 cache between runs | Section 8 cache; `ci-runs.sh` cache-hit run | PR; W7 |
| C2 java and python3 from toolchains | Container; `workflow_shape_test` container row; `toolchains-only.sh` at W7 | PR; W7 |
| C3 chunks cover every body | `chunk_coverage_test` (`chunk-coverage.py`) | PR |
| C4 hermetic sandbox on Linux CI | `common:linux`; `undeclared_read_test` under `--config=ci`; `ci-runs.sh` read-probe run | PR; W7 |
| E11 no file names the archived repository | buildgen audit (`archived-repo.sh`), required from the W6 download rewrite | PR |
| `lock-complete.py` | `lock_complete_test` | PR |
| `version-skew.py` | `module_policy` (b); at W7 against the Maven base | PR; W7 |
| `provided-leak.py` | `module_policy` (b); `release_entries_test`; at W7 on the runtime classpaths and the zip | PR; W7 |
| `ep-version.sh` | `bazel run //build:ep_aquery` | PR |
| `lombok-callers.sh` | Header compilation off; hidden patch at W7 | every build; W7 |
| `run-all.sh` | Replaced by `bazel test //...` plus `//build/faults:all` | PR; full |
| Decision rows 0 to 3 | Owner goal, verdict, bins, check form: each exit point they name has a row above | none |
| Owner: gates keep their level (16:05) | `gate_levels_test`, `workflow_shape_test` | PR |
| Owner: ModelValidator POM goes, 7 jars imported (16:05:01) | Audit; generated `java_import` | PR |
| Owner: Linux release, no Windows (16:40) | Release job; `use_home` natives | release |
| Owner: tla2tools URL kept until W6 (17:10) | `[[download]]`; audit E11 row | PR |
| Owner: no Gazelle, module targets (17:40) | Audit; one library per module | PR |
| Defect class "a tool exits 0 and drops work" | `lock_complete_test`, `--fail-if-no-tests`, audit | PR |
| Defect class "one global setting replaces a per-module setting" | Section 5 flag table; `ep_on`/`ep_off` per package; one resolution per version set | PR |

Open items the W5 plan must cover:

- The JUnit ConsoleLauncher comes from one lock, while use-core and the other modules resolve junit-jupiter 5.7.0 and 5.11.4. The pairing of the launcher's platform version with each set's engines is unverified.
- The 10 `--add-exports` in `jvm_opts` reaching VanillaJavaBuilder's javac is unverified.
- `tla_ci_test` runs `tla-ci.sh`, which calls a host `python3 -I`, builds a `USE_FORK` checkout's jars when they are missing, and writes about 3.5 GB. This contradicts the hermetic Python of section 5 and the section 2 audit.
- The Maven Enforcer rules `banDynamicVersions`, `requireNoRepositories` and `banDuplicatePomDependencyVersions` (`plugins/pom.xml`) have no carrier. The generator refuses a missing version, not a range.

## Known gaps and their fixes

| # | Finding | Change | Section |
| --- | --- | --- | --- |
| 1 | `undeclared_read_test` had no positive control and the reverse sense of `undeclared-read.sh` | The test reads an undeclared and a declared file and passes only on "No such file" for the first and success for the second; a new planted fault drops the declared file | 3, 4.8 |
| 2 | `ep_aquery_test` read a dump outside the graph, so a cached PASS could hide a changed graph | Now `//build:ep_aquery`, a `py_binary` run with `bazel run` on the same run's dump, never cached | 3, 6, 7, 9 |
| 3 | `reproducible.sh` ran with `--stamp` and could hit the disk cache | Both builds run without `--stamp` and without disk or remote cache | 7, 8 |
| 4 | No `exclusions` key; extra jars went unseen | `exclusions` on `deps`; `classpath` key; `module_policy` (b) compares both classpaths both ways | 1, 4.2 |
| 5 | A test that skips on a sandbox difference passed in silence | `allowed_skips` from the Maven reports; any other skip fails the suite; `/tmp` in the sandbox settled by `--incompatible_sandbox_hermetic_tmp` | 1, 4.3, 5 |
| 6 | Hidden faults placed in `build/faults/` against decision 17:41; `.sh` typed as `py_binary` | `//build/faults:all` runs the visible faults only, as an `sh_binary`; hidden patches run at W7 | 3, 6, 9 |
| 7 | use-core.jar had no `module-info.class`; the zip check compared with a list from the same layout | `module_policy` (a) output is a resource of the jpms jar; entries of four jars and the zip compared with a Maven baseline | 2, 3, 4.2, 4.14, 9 |
| 8 | No key for `systemPropertyVariables` or `argLine` | `tests.*.sysprops` and `jvm_args`, with paths mapped to data deps | 1, 4.3 |
| 9 | No test includes, excludes or working folder; `unit` and `it` ran the same classes | `tests.*` includes, excludes and `workdir`; generator refuses a class in both suites | 1, 2, 3, 4.3, 6 |
| 10 | "Wrote nothing outside the output tree" lost for `bazel run` targets | `writes-outside` snapshots the working tree, `~/.java` and `/tmp` around every Bazel command; planted fault named | 7 |
| 11 | THIRD-PARTY.txt and `bundle-trunk-lib` had no rule | `licenses` key and a generated `THIRD-PARTY.txt`; `bundle_lib` key and a generated `plugin_jar` | 1, 2, 3, 4.4 |
| 12 | The oracle's upstream archive was missing from `[[download]]` | Added, fetched by sha256 | 1 |
| 13 | `module_policy` (b) forbade provided jars on the module's own test classpath | `test_lib` keeps provided jars; only `lib`'s runtime classpath excludes them | 4.2 |
| 14 | Launcher-engine pairing and `jvm_opts` path presented as settled | Listed as unverified | open item |
| 15 | `tla_ci_test` needs a host `python3` and a USE fork checkout | Listed as a contradiction to resolve | open item |
| - | Three Enforcer rules dropped | Listed with no carrier | open item |

## Maven mechanisms replaced by documented practice

| Mechanism | Documented practice | URL |
| --- | --- | --- |
| `${project.version}` resolved at build time; a `--stamp` release config | `[release].version` in the model names the zip and jars; every build is unstamped | https://bazel.build/versions/8.4.2/docs/user-manual |
| Paths passed as system properties (`${repo}`, `${use.home}`, `${tla2tools}`) | Each file a test reads is a `data` dep passed as `$(rlocationpath <label>)`; the repository root is refused | https://bazel.build/versions/8.4.2/reference/be/make-variables |
| Work folders under `target/` (`work-${surefire.forkNumber}`, `plugin-skills`) | `$TEST_TMPDIR`, private to each test | https://bazel.build/versions/8.4.2/reference/test-encyclopedia |
| One Surefire or Failsafe run per module that scans the class tree with include and exclude globs | One test target per class with `--select-class`; the generator applies the globs | https://bazel.build/versions/8.4.2/reference/be/java |
| Plugin and dependency versions fixed in the POM | `bazel_dep` pins held by `--check_direct_dependencies=error` | https://bazel.build/versions/8.4.2/external/module |
| Resolution from the local repository on each build | Locked `maven.install` and `MODULE.bazel.lock` under `--lockfile_mode=error` | https://bazel.build/versions/8.4.2/external/lockfile |
| `~/.m2` kept between runs | `--disk_cache` and `--repository_cache`, keyed by the container digest | https://bazel.build/versions/8.4.2/remote/caching |
