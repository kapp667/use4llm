# Bazel migration: unit plan

Goal: the whole build of kapp667/use4llm moves from Maven to Bazel in one wave, with no dual build.
Every part the Maven model determines is generated, and no check is lost in silence.

Every unit reads `.claude/skills/bazel-reference/SKILL.md` first. The Bazel documentation is the
reference for how the build works. The Maven build says only what the build must keep.

This plan is phase W5 of `workflow.md`. It cuts phases W6 to W8 into units and PRs. The shape it
builds is `shape.md`. The checks it makes pass are the 17 scripts under `run/checks/`, listed in
`run/inventory.md`. The finish predicate is points E1 to E6 and E11 of `run/inventory.md`, and the
conditions C1 to C4.

## What changes

| Before | After |
| --- | --- |
| 12 POMs, `mvnw`, `.mvn/`; `pr.yml` jobs `changes`, `light`, `maven`, `tla-prototype`, `verdict` | `build/model.toml`, `//tools/buildgen`, five Starlark rules; `pr.yml` jobs `ci`, `verdict` |
| `full.yml` calls `pr.yml` with every steps chunk | `full.yml` runs `gate-pr,gate-full`, `//build/faults:all` and `reproducible.sh`. The cron run adds `--nocache_test_results`. `TlcChunk` is a build action, so that flag does not rerun it. U6 probes `--noremote_accept_cached` against the disk cache. |
| `maven4-compat.yml` on push to `TLA+` | Retired, a `retired` row in `[[gate]]` |
| `release.yml` on `windows-latest` | Linux container, `--config=ci`, Linux JavaFX natives, the version from `[release].version` with no stamping, a `dry_run` input |
| `upstream-intake.yml` cherry-picks POM changes | `import-pom` maps them onto `build/model.toml`; `//ci:upstream_pom_sync` refuses a dropped change |

## How the units reach `TLA+`

Two rules hold on every PR. The `TLA+ verdict` ruleset requires a green `verdict` check to merge.
The owner allows no dual build: no commit of `TLA+` holds both a POM and a Bazel build file.
`pr.yml` runs only on PRs whose base is `develop` or `TLA+` (read: `pr.yml:4-5`), and
`tla-pr-target.py` refuses to merge a PR whose base is not `TLA+` (read: `tla-pr-target.py:66-68`).
A stack based on another branch would get no CI and could not merge, so every PR here has base `TLA+`.

| Group | Units | How it lands | `verdict` on its PRs |
| --- | --- | --- | --- |
| Maven era | U0 | One PR to `TLA+`, merged with `--no-ff` on green | Maven `pr.yml`, without `changes` |
| Cutover stack | U1 to U7 | Seven PRs, each with base `TLA+`. Branch `U<k>` starts at the tip of branch `U<k-1>`, so the PR of U<k> holds U1 to U<k>. Only the PR of U7 is merged. Its merge commit brings U1 to U6, and GitHub marks their PRs merged (inferred) | The Bazel `pr.yml` at that PR's head. Each unit adds its own steps, so each PR proves its unit and every unit below it |
| Bazel era | U8, U9, U10 | One PR each to `TLA+`, in order | Bazel `pr.yml` |

Each unit of the stack is green at its own head before the next unit starts. The `verdict` of a
stack PR runs on GitHub's merge of its head into `TLA+`, so a move of `TLA+` is already in the tree
that the check builds. Merge `origin/TLA+` into branch U1, then each branch into the next, only when
GitHub reports a conflict on a stack PR, or when `TLA+` gains a file that a Bazel target or the
verify-build coverage record reads. A move that touches neither leaves every verdict valid, so the
stack is not rebuilt for it. Never rebase or force-push a stack branch. The CI job keeps the name `verdict`, because the ruleset names it, and
`workflow_shape_test` asserts the name.

Maven stops being the build at the U1 commit `build(bazel): import the build model and remove
Maven`. That commit is the first tree with no `pom.xml`, `mvnw` or `.mvn/`. On `TLA+`, the switch
happens at the merge commit of the U7 PR.

| On `TLA+` | `verdict` needs |
| --- | --- |
| Up to the U7 merge | `light` (hygiene, role split, `TLA+` base, verification sync, `//ci` lint and hook tests, the outside-Maven list, the reactor check), `maven` (`-P checks,oracle verify` on every module, the steps store, build writes, test reports, incremental use-core), `tla-prototype` |
| From the U7 merge on | `ci`: `bazel run //tools/buildgen -- check`, the git checks under `bazel run //ci:<x>`, `bazel test //... --config=ci --test_tag_filters=gate-pr`, `bazel run //build:ep_aquery`, `noop-build.sh`, `writes-outside` |

Temporary breakage is allowed inside the stack only. A stack head may lack a carrier that a higher
unit adds. No commit of `TLA+` lacks one, because only the U7 head merges, and U7's `pr.yml` holds
every carrier of `shape.md` section 7.

## Landing order and dependencies

```
U0 -> U1 -> U2 -> U3 -> U4 -> U5 -> U6 -> U7 ==merge==> TLA+ -> U8 -> U9 -> U10
```

| Unit | PR title | Depends on | Files it may touch |
| --- | --- | --- | --- |
| U0 | `ci(build): retire maven4-compat and the changes job` | `TLA+` | `.github/workflows/{pr,maven4-compat}.yml`, `ci/select-checks.sh`, `ci/test-select-checks.sh`, `ci/check-map.tsv`, `ci/outside-maven.tsv` |
| U1 | `build(bazel): import the build model and remove Maven` | U0 merged | `build/`, `tools/buildgen/`, `MODULE.bazel`, `.bazelversion`, `.bazelrc`, `*/BUILD.bazel`, every `pom.xml`, `mvnw*`, `.mvn/`, `.gitattributes`, `.github/workflows/pr.yml`, `ci/check-reactor.sh`, `run/decisions.tsv` |
| U2 | `build(java): keep Error Prone, lint, JPMS and Checkstyle` | U1 | `build/java/`, `build/rules/policy.bzl`, `plugins/TlaPlugin/gate.sh`, `build/baseline/entries/`, `pr.yml`, the generator |
| U3 | `build(test): run every Maven test suite under Bazel` | U2 | `build/rules/{junit,use_home}.bzl`, `build/model.toml`, the generator, `ci/check-{failsafe,surefire}-reports.*` |
| U4 | `build(release): build the release zip on Linux` | U3 | `build/rules/use_home.bzl`, `use-assembly/`, `release.yml`, `build/baseline/entries/`, `.claude/skills/verify-*` |
| U5 | `build(tla): run the steps chunks and the prototype CI` | U4 | `build/rules/tlc.bzl`, `build/chunks.tsv`, `prototypes/use-to-tla/ci/`, `prototypes/use-to-tla/tla-ci.sh` |
| U6 | `ci: move every PR and full gate into Bazel` | U5 | `.github/workflows/{pr,full}.yml`, `ci/`, `build/faults/`, `.claude/skills/verify-build/` |
| U7 | `ci(upstream): import upstream POM changes into the model` | U6 | `.github/workflows/upstream-{intake,watch}.yml`, `ci/upstream-*.sh`, `ci/test-upstream-intake.sh`, the generator |
| U8 | `build(tla): fetch tla2tools.jar outside the archived repository` | U7 merged, owner decision OD2 | `build/model.toml`, generated `MODULE.bazel`, the generator audit |
| U9 | `test(build): differential check against the Maven base` | U8 | `plugins/docs/bazel-migration/run/` |
| U10 | `chore(build): retire the remaining Maven callers` | U9 | `prototypes/use-to-tla/`, `plugins/docs/`, `.claude/skills/` |

No unit edits `tla-pr-target.py`, `privacy-gate.sh` or `prototypes/use-to-tla/githooks/pre-push`,
so no unit is marked "owner: Guard". The hooks call `ci/hygiene.sh`, `ci/check-role-split.sh` and
`ci/tla-base-check.sh` by path (read: `pre-push:37,60`, `privacy-gate.sh:35-36`). U6 wraps these
scripts as `sh_binary` targets at the same paths. If a hook test cannot run as an `sh_test`
without a hook edit, it stays a `bazel run` target, and the hook is not edited. A unit that finds it
must edit a hook stops, and a new unit marked "owner: Guard" carries the edit.

Units U1, U2, U3 and U4 change files from `develop` (POMs, `use-assembly/`), so each runs
use-mode's `playbooks/use-change.md`.

## Unverified risks, decided first

| Risk (`shape.md`) | Unit | Decided by | Fallback if it fails |
| --- | --- | --- | --- |
| R1. The linux-sandbox runs in a privileged container job | U1 | `//build/probe:undeclared_read_test` in the U1 CI run | Host runner plus `toolchains-only.sh` as a PR step, with the absolute-path hole logged |
| R2. `bootstrap_impl=script` starts no host `python3` | U1 | `//tools/buildgen` runs in the container, which has no `python3` | A `py_binary` launcher from the hermetic toolchain, then a logged deviation |
| R3. The disk cache stays under 3 GB at the save step. `--experimental_disk_cache_gc_max_size` collects only after the server idles 5 minutes (https://bazel.build/versions/8.4.2/remote/caching) | U1 | The cache step measures the folder before the save on the U1 CI rerun, and fails above 3 GB | Drop the flag, and prune the cache path to 3 GB in the cache step |
| R4. `bazel query 'kind("source file", deps(//...))'` lists every source | U1 | The audit's planted `*Test.java` outside `sources.test` | An explicit `filegroup` per module in the generated BUILD files |
| R5. Error Prone reaches the full JavaBuilder through `package_configuration` | U2 | The `-Xplugin:ErrorProne` argument runs the JavaBuilder's embedded copy (`shape.md` section 5, Error Prone row). `gate_test` and `ep_aquery` stay as PR checks | none |
| R6. `module-info.class` from `module_policy` (a), with `resource_strip_prefix`, lands at the jar root | U2 | Probe at W6: `release_entries_test` on use-core.jar | A `pkg_zip` merge step in place of the resource |
| R7. `neverlink` on a wrapper with `exports` keeps provided jars off dependents | U2 | Settled by source: rules_java 9.9.0 `java/private/java_info.bzl`, lines 485-489. `module_policy` (b) stays as the PR check | none |
| R8. `version_conflict_policy = "pinned"` keeps every listed transitive version | U2 | Settled by the RJE 6.10 docs (https://raw.githubusercontent.com/bazel-contrib/rules_jvm_external/6.10/docs/api.md). `module_policy` (b) stays as the PR check | none |
| R9. Each action gets an empty writable `/tmp` | U3 | Settled by the docs: `--incompatible_sandbox_hermetic_tmp` defaults to true in 8.4.2 (https://bazel.build/versions/8.4.2/reference/command-line-reference) | none |
| R10. `--fail-if-no-tests` refuses an empty suite | U3 | Settled by the JUnit docs: exit status 2 (https://docs.junit.org/5.11.4/user-guide/, section 4.3). The empty class fault stays | none |
| R11. The plugin jar leaves provided deps out | U4 | `release_entries_test` with Lombok planted in the zip | `deploy_env` on `plugin_jar` |

## Open items of `shape.md`

| Open item | Unit | Settled by | Planted fault |
| --- | --- | --- | --- |
| O1. Launcher platform version against each resolution set's engines | U3 | One ConsoleLauncher per `[[resolution]]`, taken from the same set as the module's engines. `test-parity.py` runs once on use-core and TlaPlugin against the frozen Maven reports | use-core's suite given the launcher of the 5.11.4 set: its vintage cases fail or vanish |
| O2. The `jvm_opts` of rules_java open the javac packages that the strict-deps plugin and Error Prone need | U2 | `bazel build //...` with Error Prone on | `jvm_opts` overridden with the 10 `--add-exports` alone: the strict-deps plugin fails with `InaccessibleObjectException` (measured) |
| O3. `tla_ci_test` needs a host `python3 -I`, a `USE_FORK` build and about 3.5 GB | U5 | `tla-ci.sh` calls its Python scripts as `py_binary` targets, reads USE from `//use-assembly:use_home` as data, and writes only under `$TEST_TMPDIR` | A `python3` call left in `tla-ci.sh` fails in the container; `use_home` dropped from `data` fails with a missing jar, never a fork build |
| O4. The Enforcer rules `banDynamicVersions`, `requireNoRepositories`, `banDuplicatePomDependencyVersions` have no carrier | U1 | Three new generator refusals (exit 2): a version range or `LATEST`, `RELEASE`, `+`; a repository other than `https://repo1.maven.org/maven2`; one coordinate twice in a module's `deps` | One golden fixture per refusal |

`shape.md` names four open items. O4 is the Enforcer rules.

## Copy-check rows

U1 adds the first Starlark and Python production code. U1 logs two `copy-check` rows in
`run/decisions.tsv`. The first row covers Starlark (`*.bzl`, `BUILD.bazel`), and the second covers
Python (`tools/buildgen/`, `ci/*.py`). Both compare with the probe diffs of PR #149, as
decision row `2026-12-11T18:20:30Z` requires. `check-run.py` runs both rows at the close of every
later unit, and the U10 gate requires both rows to pass.

## U0. Retire maven4-compat and the changes job

- [ ] Depends on: `TLA+`.
- [ ] Deletes: `maven4-compat.yml`; the `changes` job; `ci/select-checks.sh`, `ci/test-select-checks.sh`, `ci/check-map.tsv`; the selector test of `light`. `maven` runs every module.
- [ ] Adds: nothing.
- [ ] Result: the U0 CI run is a full `-P checks,oracle verify` of every module. Its Surefire and Failsafe reports and its jars become the frozen Maven base of U1.
- [ ] Verification: `verdict` green at the U0 head; the `maven` job log lists all 12 modules; `check-outside-maven.py` passes with the `changes` rows gone.
- Predicate points: none. Owner decisions 1 and 2 of the shape.
- Planted fault: none. The unit only deletes, and its green run is the base the later checks compare with.
- Level: PR.

## U1. Import the build model and remove Maven

- [ ] Depends on: U0 merged.
- [ ] Adds: `//tools/buildgen` (generate, `check` with the section 2 audit, `import-pom`, `golden_test`, O4 refusals); `build/model.toml` from `import-pom` on every effective POM of the U0 head; generated `MODULE.bazel`, `.bazelversion`, every `BUILD.bazel`, the 7 `java_import`s; `build/rules/antlr.bzl`; `build/java/BUILD.bazel` with the vanilla toolchain on `remotejdk_21` and header compilation off; `.bazelrc` with `common`, `linux` and `ci` configs, including `--java_language_version=21`, `--check_direct_dependencies=error`, `--flaky_test_attempts=1`, `--spawn_strategy=linux-sandbox` and `--lockfile_mode=error`; `MODULE.bazel.lock` and the RJE lock files (closed list 4.15); `//build/probe:undeclared_read_test`; `//build:lock_complete_test`; `build/baseline/entries/` and the frozen Maven reports, taken from the U0 run; `pr.yml` with one `ci` job in `ubuntu:24.04@sha256:<pin>` with `--privileged` and the disk and repository cache, plus `verdict`.
- [ ] Deletes: every `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/`; the `light` and `maven` jobs; `ci/check-reactor.sh`.
- [ ] Result: `bazel build //... --config=ci` compiles every main and test library in the container, with no host `java` or `python3`.
- [ ] Verification: `verdict` green at the U1 head; the U1 CI rerun on the same commit reports disk cache hits, and its cache folder is under 3 GB at the save step (R3); risks R1, R2 and R4 decided.
- Inventory checks: `generated-fresh.sh`, `lock-complete.py`, `undeclared-read.sh`, `toolchains-only.sh` (by the container).
- Predicate points: E1 (POM, wrapper, `.mvn/`), E2, E5 (undeclared read), C1, C2, C4.
- Planted faults: one generated `BUILD.bazel` edited by hand; `pom.xml` re-added; a hand-written `java_library` in a new package; `ci/foo.sh` with no target; a coordinate removed from a lock; a `file://` URL; the sandbox flags removed; `--spawn_strategy=linux-sandbox` removed; `MODULE.bazel` changed with `MODULE.bazel.lock` left stale; the declared file dropped from the probe's `data`; `bootstrap_impl=system_python`.
- Level: PR.

## U2. Keep Error Prone, lint, JPMS and Checkstyle

- [ ] Depends on: U1.
- [ ] Adds: the Error Prone `java_plugin` and the `ep_on`, `ep_off`, `lint_werror` package configurations. The toolchain keeps the `jvm_opts` of rules_java; `build/rules/policy.bzl` (`module_policy` a, b, c) and `//<m>:policy` per module; per-module `:provided`; `expected.json`; `//build:ep_aquery` and its `pr.yml` step, on an aquery dump taken with `--include_param_files`; `//plugins/TlaPlugin:gate_test`; `//use-assembly:release_entries_test` on the four jars.
- [ ] Result: every compile runs Error Prone 2.41.0 where the model says so, with `-Xlint:all -Werror`, the JPMS check and Checkstyle.
- [ ] Verification: `verdict` green at the U2 head; risk R6 and open item O2 decided. R5, R7 and R8 are settled by source or docs, and their checks run on the PR.
- Inventory checks: `ep-version.sh` (as `ep_aquery`), `provided-leak.py` and `version-skew.py` (as `module_policy` b), `entry-lists.py` on the four jars.
- Predicate points: E3 (gates fail on their faults: JPMS, Error Prone, lint, Checkstyle, provided scope, version skew), E4 (jars).
- Planted faults: an `exports` line removed from use-core while use-gui uses the package; a planted Error Prone source compiles; a module moved to `ep_off`; the Vanilla builder restored; a raw-type warning in TlaPlugin; one Checkstyle violation; Lombok on TlaPlugin's runtime classpath; junit-jupiter 5.11.4 on use-core's test classpath; `module-info.class` left out of use-core.jar.
- Level: PR.

## U3. Run every Maven test suite under Bazel

- [ ] Depends on: U2.
- [ ] Adds: `build/rules/junit.bzl` (`junit5_test`); `build/rules/use_home.bzl` and `//use-assembly:use_home`; one `junit5_test` per test class with one `gate-*` tag each, and the `//<m>:unit` and `//<m>:it` test suites over them; `allowed_skips` from the frozen Maven reports; `inputs` keys.
- [ ] Deletes: `ci/check-failsafe-reports.sh`, `ci/check-surefire-reports.py`.
- [ ] Result: `bazel test //... --config=ci --test_tag_filters=gate-pr` runs every unit and integration suite in the hermetic sandbox.
- [ ] Verification: `verdict` green at the U3 head; `test-parity.py` on use-core and TlaPlugin against the frozen Maven reports; open item O1 decided.
- Inventory checks: `test-parity.py` (two modules).
- Predicate points: E3 (test cases, the test-left-out gate, ArchUnit).
- Planted faults: a test class with every test method removed; a TlaPlugin `it` class given a `unit` target; an `assumeTrue(false)` test not in `allowed_skips`; an empty class tree fails the ArchUnit test; the TLA+ plugin jar left out of `use_home`.
- Level: PR (`unit`), and the level of each `[[gate]]` row for `it`.
- Open: some tests write to hard-coded `new File("target/...")` paths, such as ArchUnit results and preferences. Runfiles are read-only, so these tests fail loudly under Bazel. U3 moves each write to `$TEST_TMPDIR`. A change to a USE test file follows `playbooks/use-change.md`; a ModelValidator test file stays unchanged and gets a writable working directory instead.

## U4. Build the release zip on Linux

- [ ] Depends on: U3.
- [ ] Adds: `//<m>:plugin_jar` for `bundle_lib`; `//use-assembly:release_zip` with Linux natives; generated `THIRD-PARTY.txt`; the zip rows of `release_entries_test`; `release.yml` in the Linux container with a `dry_run` input; `reproducible.sh` in `release.yml`. The verify skills that drive `use-gui.jar` read it from `bazel build //use-assembly:use_home`, each under `maintain-verification-skill`.
- [ ] Deletes: the Windows release job; `ci/check-jar-source.sh`.
- [ ] Result: the release zip builds on Linux with the entries of the Maven base.
- [ ] Verification: `verdict` green at the U4 head; each rewired verify skill passes its journeys; risk R11 decided.
- Inventory checks: `entry-lists.py` (zip), `reproducible.sh`.
- Predicate points: E4 (zip), E5 (identical cold builds).
- Planted faults: Lombok in the zip; a zip entry outside the allow list; a build timestamp written into one zip entry, which `reproducible.sh` must catch.
- Level: PR (`release_entries_test`), release (`release_zip`, `reproducible.sh`).

## U5. Run the steps chunks and the prototype CI

- [ ] Depends on: U4.
- [ ] Adds: `build/rules/tlc.bzl` (`tlc_chunk`); `build/chunks.tsv`; the generated `prototypes/use-to-tla/ci/BUILD.bazel`; `chunk_coverage_test`; `//prototypes/use-to-tla:tla_ci_test` with `http_file` inputs. `tla2tools.jar` keeps its current URL in `[[download]]` (owner row `2026-12-11T17:10:00Z`).
- [ ] Deletes: the `tla-prototype` job; the steps store of passed digests.
- [ ] Result: the steps check gives `PASS 240`; a plugin-only change reruns no TLC action whose spec is unchanged.
- [ ] Verification: `verdict` green at the U5 head; open item O3 settled.
- Inventory checks: `chunk-coverage.py`.
- Predicate points: C3, E3 (steps check, prototype CI).
- Planted faults: one body dropped from `build/chunks.tsv`; a TLC action that lists the plugin jar reruns after a plugin-only change; a `python3` call left in `tla-ci.sh`.
- Level: PR (`gate-pr` chunks), full (`gate-full` chunks).

## U6. Move every PR and full gate into Bazel

- [ ] Depends on: U5.
- [ ] Adds: `//ci:*` tests for the `light` checks that read files; `sh_binary` and `py_binary` targets for the git checks at their current paths; `//ci:gate_levels_test`; `//ci:workflow_shape_test`; `ci/outside-bazel.tsv`; the `writes-outside` and `noop-build.sh` steps; `//build/faults:all` with the visible patches in `build/faults/`; `full.yml` with `gate-pr,gate-full`, `//build/faults:all`, `reproducible.sh`, and `--nocache_test_results` on the cron run. `verify-build` is rewritten under `maintain-verification-skill`.
- [ ] Deletes: `ci/check-build-writes.sh`, `ci/test-check-build-writes.sh`, `ci/audit-writes.sh`, `ci/check-outside-maven.py`, `ci/test-check-outside-maven.sh`, `ci/outside-maven.tsv`, and the `light` test of the build-writes and report checks.
- [ ] Result: `pr.yml` and `full.yml` carry every row of `shape.md` section 7.
- [ ] Verification: `verdict` green at the U6 head; a `workflow_dispatch` run of `full.yml` on the U6 branch is green; `verify-build` passes.
- Inventory checks: `noop-build.sh`, `planted-fault.sh` (visible faults), `reproducible.sh` (full).
- Predicate points: E1 (no `mvn` in a workflow), E3 (every visible gate fails on its fault), E5 (no-op build).
- Planted faults: a test re-tagged `gate-full` with no decision row; `--norun_validations` in a workflow; the tag filter removed from `full.yml`; `run: python3 ci/foo.py`; the container line removed; a `//ci:<git check>` that writes a file in `/tmp`; a second `bazel build //...` that runs one action.
- Level: PR (`ci` job), full (`//build/faults:all`, `reproducible.sh`).

## U7. Import upstream POM changes into the model

- [ ] Depends on: U6.
- [ ] Adds: `import-pom <pom path> <blob>`, which `ci/upstream-intake.sh pick` runs on a modify/delete conflict of a deleted upstream `pom.xml`; the `[upstream_pom]` table; `//ci:upstream_pom_sync`; `upstream-watch.yml` reports each `[upstream_pom]` row that differs from upstream main.
- [ ] Result: an upstream POM change reaches `build/model.toml` or fails the intake PR.
- [ ] Verification: `verdict` green at the U7 head; `ci/test-upstream-intake.sh` replays one upstream commit that touches `use-core/pom.xml`.
- Predicate points: E1 (no active script calls Maven), E2 (`import-pom` reruns the generator).
- Planted fault: the conflict resolved with `git rm pom.xml` and the change dropped.
- Level: PR (`upstream_pom_sync`), weekly (intake, watch).
- Merge: the U7 PR merges into `TLA+` with `--no-ff`. Its merge commit is where `TLA+` stops building with Maven.

## U8. Fetch tla2tools.jar outside the archived repository

- [x] Depends on: U7 merged; owner decision OD2.
- [x] Changes: the `tla2tools.jar` `[[download]]` URL, with the same sha256; the audit's E11 row turns on.
- [ ] Verification: `verdict` green; `archived-repo.sh` reports 0 lines.
- Inventory checks: `archived-repo.sh`.
- Predicate points: E11.
- Planted fault: the archived URL re-added fails `bazel run //tools/buildgen -- check`.
- Level: PR.
- Audit scope: the E1 build files (`.github/`, `ci/`, `use-assembly/`, Bazel files). `tla-pr-target.py` names the archived repository to refuse it and stays out of scope.

## U9. Differential check against the Maven base

- [x] Depends on: U8.
- [x] Runs on the U8 merge commit: `test-parity.py` on every module; `entry-lists.py`, `version-skew.py` and `provided-leak.py` against the Maven base; `planted-fault.sh` with the hidden patches of decision row 17:41, `lombok-callers.sh` included; `toolchains-only.sh`; `ci-runs.sh` on a green `verdict`, the nightly `full.yml`, a `release.yml` run with `dry_run: true`, the cache-hit rerun and the read-probe run.
- [x] Adds: the evidence files and one decision row per check under `run/`.
- [ ] Verification: every check gives its expected exit code; each binding number of `inventory.md` is inside its fail threshold.
- Predicate points: E3, E4, E5, E6, C1, C2, C4 (each against the Maven base or a CI run).
- Planted faults: the broken variants that decision rows `17:43:00Z` moved to W7.
- Level: run once, never in CI.

## SD. Strict Java deps

Added after U9, at the owner's request (issue #196). It sits between U9 and U10, so that the U10 merge commit holds every finish point.

- [x] Depends on: U9 merged.
- [x] Changes: the Java toolchain uses the full JavaBuilder, so strict Java deps runs; every dependency it reported is declared in `build/model.toml`; `provided-leak.py` reads the `--direct_dependencies` of the Javac action.
- [x] Verification: a plugin that uses Lombok or Guava without declaring it fails with a `[strict]` error that names the label; `provided-leak.py` passes on the U10 head.
- Open: the Error Prone 2.41.0 jar registers the plugin and the JavaBuilder's 2.50.0 runs (#200). The javafx classifier is `linux` only (#199).

## U10. Retire the remaining Maven callers

- [x] Depends on: U9 and SD, both merged.
- [x] Deletes or rewires every remaining Maven call: 44 scripts, docs and skills. `docs/scripts/Maven/` is deleted.
- [ ] PR #149 closes without merge, and its branch stays. The owner closes it.
- [ ] Verification: `no-maven.sh` reports 0 hits; `bazel build //...` after U10 runs 0 actions, so no build input changed since U9; `checks/run-all.sh` passes on the U10 head; both `copy-check` rows pass.
  Measured on the U10 head: `no-maven.sh` 0 hits; `run-all.sh` 22 of 22; `check-run.py` runs one `copy-check` row, the Python one, and it passes. The 0-action claim does not hold as written. 65 files that U10 changed are build inputs, 51 shell scripts and 14 Markdown files (`run/evidence/u10-build-inputs.txt`). No Java source, BUILD file or toolchain input changed. The box stays open until the U10 merge CI runs.
- Inventory checks: `no-maven.sh`, `run-all.sh`.
- Predicate points: E1. The U10 merge commit is the one commit where every point holds.
- Planted fault: one `mvn` call re-added to a prototype script fails `no-maven.sh`.
- Level: PR (`workflow_shape_test`, audit), W8 (`no-maven.sh`).

## Owner decisions the plan needs

The owner approved OD1 and OD2 on 2026-12-11. The owner publishes the release of OD2 when U8 starts.

| Id | Decision | Why it is needed | Alternative |
| --- | --- | --- | --- |
| OD1 | The cutover stack keeps the PRs of U1 to U7 open to `TLA+` at once | The protocol rule "no PR to `TLA+` open before the next unit" blocks a stack, and only a stack lands Bazel with no dual build and one PR per unit | One PR with U1 to U7 as commits, each pushed after the previous head is green. It breaks "one PR per unit" |
| OD2 | A host for `tla2tools.jar` with the same sha256, outside `kapp667/use4llm-plugins` | The jar is on no Maven repository, and the build cannot create a GitHub release | U8 waits; E11 stays open |

## Progress

Each unit closes with a `gate: unit <id>` row and a `unit-close` row in `run/decisions.tsv`. `check-run.py` fails a unit whose close row is missing. This table changes in the PR that closes each unit.

| Unit | State | PR |
| --- | --- | --- |
| U0 | merged | #158 |
| U1 | merged | #161 |
| U2 | merged | #166 |
| U3 | merged | #168 |
| U4 | merged | #172 |
| U5 | merged | #176 |
| U6 | merged | #178 |
| U7 | merged | #186 |
| U8 | merged | #191 |
| U9 | merged | #197 |
| SD | merged | #201 |
| U10 | built, CI pending | |

## How W6 runs

Recommended: Autonomous run, with the finish predicate as its exit condition. The units form one
chain in which each waits for the one below it, so Autopilot-full's parallel owners gain nothing,
and Autopilot-stack bases each PR on its parent branch, where `pr.yml` does not run.

## Finish predicate and the unit that proves it

| Point | Proved by | Inventory check | Level after the migration |
| --- | --- | --- | --- |
| E1. No POM, wrapper or `.mvn/` | U1 | buildgen audit | PR |
| E1. No active script calls Maven | U6, U7, U10 | `no-maven.sh` | PR (`workflow_shape_test`), W8 |
| E2. The generator reproduces every generated file | U1 | `generated-fresh.sh` | PR |
| E3. Every Maven test case, same verdict | U3 (two modules), U9 (all) | `test-parity.py` | W7, then PR (audit, `--fail-if-no-tests`) |
| E3. Every gate fails on its planted fault | U1 to U7 (each unit's faults), U6 (visible, end to end), U9 (hidden) | `planted-fault.sh` | PR, full, W7 |
| E4. Jar and zip entry lists match the Maven base | U2 (jars), U4 (zip), U9 (against the Maven base) | `entry-lists.py` | PR, W7 |
| E5. An undeclared read fails | U1 | `undeclared-read.sh` | PR |
| E5. Two cold builds give identical jars and zip | U4, U6 | `reproducible.sh` | full, release |
| E5. A no-op build runs 0 actions | U6 | `noop-build.sh` | PR |
| E6. `verdict`, nightly and release dry run are green | U9 | `ci-runs.sh` | W7 |
| E11. No build file names `kapp667/use4llm-plugins` | U8 | `archived-repo.sh` | PR |
| C1. CI keeps a cache between runs | U1 (R3), U9 | `ci-runs.sh` cache-hit run | PR, W7 |
| C2. `java` and `python3` come from toolchains | U1 (R2, container), U9 | `toolchains-only.sh` | PR, W7 |
| C3. The steps chunks cover every body | U5 | `chunk-coverage.py` | PR |
| C4. The hermetic sandbox runs on Linux CI | U1 (R1), U9 | `ci-runs.sh` read-probe run | PR, W7 |
