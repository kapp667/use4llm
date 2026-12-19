# Step 3: the handover inventory

The checks under `checks/` carry the handover. This inventory holds what they cannot carry. Every
row names its check or says why none fits. `checks/run-all.sh` reruns every check that has a
cheap real artifact today, on its pass case and its broken variant. `evidence/run-all.txt` and
`evidence/maven-and-ci-runs.txt` hold the measured runs. The hidden checks live outside the
repository and are run at W7.

## Exit criteria and their checks

| Exit | Check | Broken variant rejected today | Runs on production at |
| --- | --- | --- | --- |
| E1. No POM, wrapper or `.mvn/`; no active script calls Maven | `no-maven.sh` | The repository: 36 hits | W8 |
| E2. The generator reproduces every generated file | `generated-fresh.sh` | None yet: no generator exists | W6 and every CI run |
| E3. Every Maven test case runs under Bazel with the same verdict | `test-parity.py` | 49 of 331 cases, the two packages the first prototype ported | W7 |
| E3. Every gate fails on its cheapest planted fault | `planted-fault.sh` | A JPMS gate that compiles use-core alone passes the fault | W7 |
| E4. Jar and zip entry lists match the Maven base | `entry-lists.py` | use-core without `module-info.class` | W7 |
| E5. An undeclared read fails | `undeclared-read.sh` | Needs the production build | W7 |
| E5. Two cold builds give identical jars and zip | `reproducible.sh` | Needs a stamped build | W7 |
| E5. A no-op build runs 0 actions | `noop-build.sh` | Needs the production build | W7 |
| E6. `verdict`, nightly and release dry run are green | `ci-runs.sh` | A PR commit whose `verdict` failed | W7 |
| C1. CI keeps a cache between runs | `ci-runs.sh` on the cache-hit run | Needs the CI cache step | W7 |
| C2. `java` and `python3` come from toolchains | `toolchains-only.sh` | Needs the production build | W7 |
| C3. The steps chunks cover every body | `chunk-coverage.py` | One body dropped; 4 chunks of 20 | W6 |
| C4. The hermetic sandbox runs on Linux CI | `ci-runs.sh` on the read-probe run | Needs the CI job | W7 |
| E11. No build file names `kapp667/use4llm-plugins` | `archived-repo.sh` | The repository: 0 lines | W6, when the downloads are rewritten |

## Decisions

| Decision | Failure it prevents | Check |
| --- | --- | --- |
| Targets are one library per Maven module, taken from the POM. Package targets are refused | Package targets in use-core form 19 dependency cycles over 15 targets, and the build fails | None fits: the generator's target list is the decision. W4 states it in the shape |
| Gazelle is not used | Its first build compiled protobuf from source for 1247.6 s, and it needs three host overrides | None fits: no Gazelle file may exist, which `generated-fresh.sh` lists |
| The release builds on Linux with the Linux JavaFX natives (owner row `2026-12-11T16:40:00Z`) | A Windows classifier pinned on Linux pulls the Linux siblings onto the runtime classpath | `entry-lists.py` on the zip |
| The ModelValidator POM goes; its 7 `system` jars become imports (owner row `2026-12-11T16:05:01Z`) | A kept POM is the dual build the owner ruled out | `no-maven.sh` |
| `tla2tools.jar` keeps its current URL until W6 rewrites the downloads (owner decision) | A second source for the jar with another hash | `archived-repo.sh` passes after W6 |
| Each gate keeps its current level (owner row `2026-12-11T16:05:00Z`) | A gate moved off the PR level with no owner word | None fits: W4 maps each gate to its level |
| The steps check gets one action per chunk and per TLC stage, and the TLC stage does not read the plugin jar | A plugin change that leaves a chunk's spec unchanged reruns its TLC runs | `chunk-coverage.py` for coverage; the cache rerun count is a binding number below |

## Refusal boundaries

| Boundary | Failure it prevents | Check |
| --- | --- | --- |
| The pin refuses a lock that lacks a requested coordinate | The `maven` resolver exited 0 with 1 of 7 requested `win` jars | `lock-complete.py` |
| The pin refuses an artifact with no https repository | A lock that only works with the local Maven cache present | `lock-complete.py` |
| A downstream module never sees an upstream `provided` dependency | Lombok and `org.eclipse.jdt.annotation` on the TLA+ plugin's classpath | `provided-leak.py`, hidden zip check |
| Each module tests at the versions Maven resolves for it | use-core tests on junit-jupiter 5.11.4 with the vintage engine 5.7.0 | `version-skew.py` |

## Tool traps, at pinned versions

| Trap | Version | Failure it prevents | Check |
| --- | --- | --- | --- |
| `--experimental_use_hermetic_linux_sandbox` needs `/usr`, `/bin`, `/lib`, `/lib64`, `/etc` and `/proc` mounted, and Javac and Turbine out of workers | Bazel 8.4.2 | `java` exits 127 on `libjli.so`; a worker reads the source tree | `undeclared-read.sh` |
| `--sandbox_tmpfs_path=<repo>` is refused when the output root starts with the same characters | Bazel 8.4.2 | The test never runs | `undeclared-read.sh` |
| Bazel's local action cache keeps one record per output, so a reverted change reruns TLC | Bazel 8.4.2 | A revert costs a full steps run without `--disk_cache` or a remote cache | `ci-runs.sh` cache-hit run |
| The default JavaBuilder embeds Error Prone 2.50.0, and no flag selects another. The build uses that JavaBuilder since #196 | rules_java 9.9.0 | Error Prone runs at 2.50.0 while the lock names 2.41.0 (issue #200) | `ep-version.sh` |
| The vanilla toolchain configuration sets no `java_runtime`, and analysis crashes with a NullPointerException. VanillaJavaBuilder also ignores `--strict_java_deps` | rules_java 9.9.0 | A crash in place of a build. With the vanilla builder, an undeclared dependency compiles | None fits for the crash: the build fails loudly. The `sd-strict-lombok` and `sd-strict-guava` faults cover the strict-deps case |
| Lombok refuses to run in Turbine; `generates_api = True` does not help | Lombok 1.18.42 | A caller of a Lombok getter in another module fails with "cannot find symbol" | `lombok-callers.sh` |
| Delombok with `module-info.java` present exits 0 and writes the sources unchanged | Lombok 1.18.42 | A missing expansion shows only in a caller | `lombok-callers.sh` |
| Bazel compiles on the class path, so `module-info.java` is never checked | rules_java 9.9.0 | A removed `exports` line builds | `planted-fault.sh` with the hidden JPMS fault |
| The `maven` resolver requires a lock file; an empty one starts it | rules_jvm_external 6.10 | Exit 48, "does not generate repository" | None fits: the build fails loudly |
| A rules_jvm_external repository named `maven` collides with `protobuf` and `bazel_worker_java` | rules_jvm_external 6.10 | The same exit 48 | None fits: the build fails loudly |
| `MODULE.bazel` changed without a pin makes every build refuse | rules_jvm_external 6.10 | A parity run fails without naming the dependency | `lock-complete.py` after each generation |
| rules_jvm_external 6.10 does not load on Bazel 9 | Bazel 9.3.3 | A Bazel upgrade breaks the build | None fits: `.bazelversion` pins 8.4.2 |
| Maven Central answers HTTP 429 to parallel pin requests | Maven Central | Four pin attempts; a lock with 1 artifact and exit 0 | `lock-complete.py` |
| Tests that start a process need `${TEST_SRCDIR}/${TEST_WORKSPACE}` paths and the module folder as working folder; `-Duser.dir` breaks the launcher | Bazel 8.4.2 | 14 of 28 test classes fail | `test-parity.py` |
| ArchUnit finds no class in a jar; the tests need an unpacked class folder | ArchUnit 1.3.0 | "no class in org.tzi.use.tla.api" | `test-parity.py` |
| Bazel splits `javacopts` as a shell does, so `-Xplugin:ErrorProne ...` must be quoted as one argument | Bazel 8.4.2 | Error Prone flags read as separate javac options | `ep-version.sh` |
| The JavaFX parent POM picks its classifier by host profile, and a `win` jar depends on its `linux` sibling | JavaFX 21.0.5 | Two sets of natives on one classpath | `entry-lists.py` on the zip |

## Known mistakes and open issues

| Item | Mark | Failure it prevents | Check |
| --- | --- | --- | --- |
| `TypeImpl.java:79`, `conformsTo(Type)` recurses without a condition (Error Prone `InfiniteRecursion`) | carry: a use-core change takes the three roles | A stack overflow at run time | None fits: Error Prone 2.41.0 is off for use-core, as in Maven |
| `MObjectOperationCallStatement.java:218`, `if (null != null)` is always false | carry | Dead code hides a missing branch | None fits, same reason |
| The JPMS module path was listed by hand and drifts when a `requires` line changes | fix in W6: generate it from the model | A new `requires` with no module path entry | `planted-fault.sh` with the JPMS fault |
| The Error Prone plugin applies only to targets that list it | fix in W6 | A new plugin library with no Error Prone | `ep-version.sh` |
| The test runtime classpath was never compared, only the javac classpath | fix in W7 | A test that passes on a jar Maven would not give it | `test-parity.py` runs the tests; the classpath itself has no check |
| A release zip with `win` natives needs a green Windows run first (issue #152) | drop: the owner keeps no Windows task | Nothing | None |
| CRLF text entries if a release ever builds on Windows | drop, same reason | Nothing | None |
| Bugs of the throwaway judges, such as the module-folder prefix match | drop: the code is throwaway | Nothing | None |

## Measured numbers

| Number | Value | Binding | Fail threshold | Noise floor |
| --- | --- | --- | --- | --- |
| TLA+ plugin test cases under Maven | 331 (1 Surefire, 330 Failsafe) | binding | any case missing or with another verdict | 0, the count is exact |
| Steps check cases on 20 bodies | `PASS 240` | binding | any `FAIL` line | 0 |
| Steps check bodies | 279 | binding | a body in no chunk or in two | 0 |
| TLC actions rerun after one chunk's spec changes | 3 of 4 chunks, one stage each | binding | a TLC action for a chunk whose spec did not change | 0 |
| No-op build actions | 0 | binding | 1 action | 0 |
| Cold builds with identical jars | 3 of 3 | binding | 1 differing artifact | 0 |
| Zip entries outside `use-gui.jar` equal to the published zip | 516 of 518 | binding | an entry outside the allow list | 0 |
| Warm no-op wall time | 0.2 s | free to move | none | not measured |
| Cold build of the three jars | 60.4 s and 58.6 s | free to move | none | about 2 s, from the two runs |
| Cold build of the Gazelle binary | 1247.6 s | free to move: Gazelle is not used | none | one run |

## Defect classes the probes kept finding

| Class | Seen | Gate for step 7 |
| --- | --- | --- |
| A tool exits 0 and drops work | The `maven` resolver with 1 of 7 jars; delombok in module mode; a pin with 1 artifact | Check the output against the request, never the exit code alone: `lock-complete.py`, `lombok-callers.sh` |
| Bazel drops a Maven check without a message | JPMS, Error Prone version, Lombok under Turbine | One planted fault per Maven check: `planted-fault.sh`, `ep-version.sh` |
| One global setting replaces a per-module setting | One version per artifact; `--nojava_header_compilation` for the whole graph; the toolchain for every module | `version-skew.py`; W4 names every global flag with its reason |
| A transitive dependency that Maven hides reaches Bazel's classpath | `provided` Lombok and `org.eclipse.jdt.annotation` | `provided-leak.py` and the hidden zip check |
| The proxy or Maven Central refuses a fetch | `go.dev`, GitHub archives of unattached repositories, HTTP 429 | None fits: the refused host is proposed to the owner at once, per the environment rule |
