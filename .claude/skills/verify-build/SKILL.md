---
name: verify-build
description: Check the promises of the Bazel build and the CI workflow of this repository. The generator audit refuses every hand change to the build. The dependency locks cannot drift. Every action runs in the hermetic Linux sandbox. The generator runs on the hermetic Python toolchain. The build keeps Error Prone, lint, JPMS descriptors and Checkstyle. The jar entries match the Maven base. Provided jars stay off the runtime classpath. The pinned versions hold. Every Maven test suite runs under Bazel at its gate level with the same cases. Suite selection follows Surefire and Failsafe. A skipped or empty test is refused. Test paths map to the test temp folder or to runfiles. The USE home holds the plugin jars. Tests run with the build's own JDK and Python. The release zip holds the entries of the Maven zip with the right modes, no provided dependency, and the same bytes in two cold builds. The steps check runs in 14 cached chunks that cover every body once, and a plugin change that leaves the generated spec alone does not rerun TLC. The prototype CI runs as one test with the USE home as input and the toolchain interpreter on its PATH. The workflows keep their shape, and every CI action outside Bazel is listed. Every test has one gate level. A rerun does no work. The job writes nothing outside Bazel's output tree. Every planted fault is caught, and the release zip is reproducible. The git, lint, link, actionlint and checksum checks of CI fail on their faults. An upstream POM change reaches the model or fails the intake. Use when ci/verification-sync.sh marks verify-build STALE, and then only for the promises whose covered files changed.
---

# Verify the build

The skill checks the Bazel build, driven with `bazelisk`, and the CI workflow
`.github/workflows/pr.yml`. Each journey plants one fault in a clone of the commit under test and
checks that the build refuses it with the stated message. CI never runs this skill.

## Cost rules

These rules are the owner's decision of 2026-12-11. They keep the skill cheaper than the work
that the build saves.

- Each promise has one planted fault, the cheapest that can fail it.
- When a CI check already proves a promise, the feature file cites that check. Do not drive that
  promise by hand.
- Run the skill only when `ci/verification-sync.sh` prints `STALE verify-build`. Drive only the
  journeys whose covered files are in that line. There is no calendar run.
- When no covered file changed, do nothing.

## Launch

There is no server to start. Each journey clones the checkout that `CHECKOUT` names into
`$VERIFY_BUILD_ROOT/tree`. `CHECKOUT` defaults to the checkout that holds the script. Every journey
of a run uses that one path, so all journeys of a run share one Bazel output base under
`$VERIFY_BUILD_ROOT/bazel`.

1. Commit the change under test. A journey refuses a checkout with uncommitted changes.
2. Set `VERIFY_BUILD_ROOT` to a folder on a disk with about 2 GB free. The journey `entries-timestamp-in-zip` needs about 4 GB. The default folder is
   `${TMPDIR:-/tmp}/verify-build`.
3. Optional. Set `VERIFY_BUILD_CI_PATH` to a folder that holds the tools a build action needs, with no
   `java`, `python3` or compiler, as the CI container does. The Error Prone, JPMS, jar-entries,
   Checkstyle, provided-scope, version-skew and tests journeys build with that folder as their whole `PATH`.
   When it is unset, `scripts/lib-u2.sh` links the tools named in its `CI_TOOLS` list into a folder
   under the run's work folder.

## Doctor

Run this command. It must print `SCOPE PASS: 64/64 trees give exactly their planted findings` and
exit 0 in a few seconds.

```sh
	python3 .claude/skills/verify-build/scripts/buildgen_audit_scope.py .
```

Then run `bash ci/verification-sync.sh`. The `verify-build` line names the covered files that
changed since the sync commit.

## Drive

1. Read the `STALE verify-build` line. Map each file in it to its journeys with the coverage
   record below.
2. Open the feature file of each such journey in [the feature map](features/README.md).
3. Run the journeys in one batch.

	```sh
		bash .claude/skills/verify-build/scripts/run-journeys.sh <log dir> <journey>.sh ...
	```

	With no journey named, the script runs all 80 journeys. Each journey prints `PASS: <name>` and exits 0 when the
	build refuses its fault as stated. The batch prints `ALL PASS` or `SOME FAIL`.
4. When `tools/buildgen/buildgen.py` changed, also run the scope check of the doctor.

## Evidence

- Keep `<log dir>`. It holds one log per journey and `summary.txt`. `summary.txt` has one line per
  journey with its result and time.
- Record the command, the exit code and the proving line in `## Shown to fail` below.
- Move the sync commit to the commit you checked, in the same commit as the record.

## Cleanup

- Each journey shuts down every Bazel server it started, on any exit. That includes the server
  that `buildgen check` starts in its temporary copy of the tree. The journey also deletes the
  output base of that server.
- `scripts/run-journeys.sh` deletes `$VERIFY_BUILD_ROOT` after the last journey. Only the logs
  remain.
- After a killed run, run any journey again. Its setup stops a server left in
  `$VERIFY_BUILD_ROOT/tree`.

## Helpers

- Every journey sources `scripts/lib.sh`. The file holds the clone, the lock, the private `HOME`
  whose `.bazelrc` puts every output base under `$VERIFY_BUILD_ROOT/bazel`, the server cleanup,
  and the assertions.
- The Error Prone, JPMS, jar-entries, Checkstyle, provided-scope and version-skew journeys source
  `scripts/lib-u2.sh`. That file sources `lib.sh`. It adds the CI `PATH` and two commands. `bz`
  builds, and `bzt` tests. It also adds the helpers for the build, the Error Prone aquery and the
  failure assertions.
- The tests journeys and `skew-exclusion-removed` source `scripts/lib-u3.sh`. That file sources
  `lib-u2.sh`. It adds `test_ok` and `test_fails`. Both run `bazel test` with the standard tools on
  `PATH`. It adds `regen`, which runs the generator, and `plant_test_class`, which adds a JUnit 5
  class to use-core. It sets `COURSIER_CACHE` to `$HOME/.cache/coursier` when the variable is unset.
- The release journeys (the U4 `entries-*.sh` files and `tests-zip-plugin-jar-source`) source
  `scripts/lib-u4.sh`. That file sources `lib-u3.sh`. It adds `plant`, which edits a file of the
  clone with the host `python3` and commits the fault, and `repro`, which runs
  `plugins/docs/bazel-migration/run/checks/reproducible.sh` on two exports of `HEAD`. The zip
  builder of `rules_pkg` needs `python3`, so `repro` builds with `$CUT:/usr/bin:/bin`. `bz` has
  no `python3` and exits 127 on a zip build. Build the zip through `bzt` or `repro`.
- The journeys of the steps chunks and the prototype CI (`steps-*.sh` and `ci-*.sh`) source
  `scripts/lib-u5.sh`. That file sources `lib-u4.sh`. These journeys make claims about the `PATH` of
  the CI container. So `bzc` runs `bazel test` with `$CUT` as the `PATH` of every action and test,
  and `ctest_ok` and `ctest_fails` use it. Bazelisk is a node script, and `$CUT` has no node on some
  hosts. So `bz` and `bzc` run the Bazel 8.4.2 binary that bazelisk downloaded. `bz` links that binary
  as `bazel` for the second server that `buildgen check` starts. `plant_fn <name>` runs one plant of
  `scripts/u5-plants.py` in the clone and commits it. A journey on `tla_ci_test` runs about 16
  minutes cold.
- The journeys of the CI checks (`ci-*.sh`, `shape-*.sh`, `gate-full-without-row.sh`, `faults-*.sh`,
  `rerun-stamped-genrule.sh` and `writes-hygiene-touch.sh`) source `scripts/lib-u6.sh`. That file sources
  `lib-u5.sh`. It adds the mount pair of the cut `PATH` to the private `.bazelrc`, so every Bazel run of a
  journey sees the tool folder. It adds `plant6 <name>`, which runs one plant of `scripts/u6-plants.py` in
  the clone and commits it, `shape_ok` and `shape_fails <regex>...` for `//ci:workflow_shape_test`, and
  `gate_levels_run`, which dumps the tests of the clone and runs `//ci:gate_levels` on the dump. A journey
  on `//build/faults:all` or on `ci/reproducible.sh` runs more than 15 minutes cold.
- The journeys of the upstream POM sync (`ci-import-pom-unmapped.sh`, `ci-pom-dropped-by-git-rm.sh`,
  `shape-upstream-maven.sh` and `buildgen-table-bad-blob.sh`) source `scripts/lib-u7.sh`. That file sources
  `lib-u6.sh`. It adds `plant7 <name>`, which runs one plant of `scripts/u7-plants.py` in the clone and commits it,
  and `X`, the upstream commit that the intake replays. `u7-plants.py edited_pom comment|artifact` prints the
  blob of the `use-core/pom.xml` row of the model, edited as the argument says.
- The journey of the `tla2tools.jar` release URL (`buildgen-archived-url.sh`) sources `scripts/lib-u8.sh`.
  `lib-u8.sh` sources `lib-u7.sh` and adds `plant8 <name>`. `plant8` runs one plant of `scripts/u8-plants.py` in
  the clone and commits it. `u8-plants.py archived_url` puts the archived repository back in the `url` line of
  `build/model.toml` and `MODULE.bazel`.
- `scripts/run-journeys.sh <log dir> [journey.sh ...]` runs journeys one after the other on one
  output root. It exits 0 on `ALL PASS` and 1 on `SOME FAIL`.
- `scripts/buildgen_audit_scope.py <checkout> [--buildgen <buildgen.py>]` runs the scope check.
  It drives the `buildgen.py` of the checkout, or the one given, with `fake_bazel.py` of the
  checkout as `bazel`. It exits 0 on `SCOPE PASS`, 1 on `SCOPE FAIL`, and 2 with `REFUSE:` when
  an input is missing.

## Coverage record

| File | Covered part |
| --- | --- |
| `tools/buildgen/buildgen.py` | The audit of `check`: the scope check and the `buildgen-*` journeys. The upstream POM table and `import-pom`: `buildgen-table-bad-blob`, `ci-import-pom-unmapped`. The test refusals: `tests-it-class-left-out`, `tests-skip-not-allowed`, `skew-exclusion-removed`, `tests-test-only-skew`. The release refusals: `entries-layout-outside-root`, `entries-third-party-hand-edit`. The chunk refusal: `steps-chunks-not-regenerated`. The `archived-repo` rule: `buildgen-archived-url` and the scope case `archived-repo-named` |
| `tools/buildgen/fake_bazel.py` | The `bazel query` stand-in of the scope check |
| `tools/buildgen/fixtures/base` | The fixture of the scope check, with an empty `[upstream_pom]` table |
| `build/model.toml` | Every journey: the generated `BUILD.bazel` files, `MODULE.bazel` and the `[[uncovered]]` rows. The `[release].layout` rows and the `optional` flag: `entries-extra-zip-entry`, `entries-bin-use-mode`, `entries-optional-dep-leaks`, `entries-timestamp-in-zip`, `entries-layout-outside-root`. The `[upstream_pom]` rows: `buildgen-table-bad-blob`, `ci-import-pom-unmapped`, `ci-pom-dropped-by-git-rm`. The `tla2tools` download url: `buildgen-archived-url` |
| `.bazelrc` | `probe-*`, `spawn-strategy-removed`, `bootstrap-system-python`, `lock-stale-module-lock`, `shape-bazelrc-flag-removed`, `rerun-stamped-genrule` |
| `MODULE.bazel` | `lock-*`, `bootstrap-system-python`, `ci-download-sha-digit`: the locked downloads of the CI tools. The `tla2tools` download url: `buildgen-archived-url` |
| `build/BUILD.bazel` | `lock-coordinate-removed`, `lock-file-url`: the target `//build:lock_complete_test` |
| `build/probe` | `probe-*`: the target `//build/probe:undeclared_read_test` |
| `.github/workflows/pr.yml` | `spawn-strategy-removed`: the build step and the step that calls `ci/check-runners.sh`. `shape-*`: the steps, the container and the setup that the shape test reads. `ci-pom-dropped-by-git-rm`: the step that runs `//ci:upstream_pom_sync` |
| `build/java/BUILD.bazel` | No journey. The toolchain (the full JavaBuilder, strict Java deps, Error Prone) is proved in CI by the rows `u2-javabuilder`, `sd-strict-lombok`, `sd-strict-guava` and `u2-error-prone-source` of `build/faults/faults.tsv` |
| `build/ep_aquery.py` | `ep-aquery-*`: the check of the Javac actions |
| `build/rules/policy.bzl` | `jpms-*`, `checkstyle-*`, `provided-lombok-runtime`, `skew-junit-jupiter`: the module, Checkstyle and classpath checks |
| `build/generated/expected.json` | `ep-gate-test-moved-off` |
| `build/baseline/entries` | `entries-*`: the Maven jar entry lists |
| `build/generated/THIRD-PARTY.txt` | `entries-third-party-hand-edit` |
| `build/rules/fat_jar.bzl` | `entries-optional-dep-leaks`, `entries-lombok-in-plugin-jar`: the fat jar rule |
| `plugins/docs/bazel-migration/run/checks/reproducible.sh` | `entries-timestamp-in-zip` |
| `plugins/assembly-checks/BUILD.bazel` | `tests-zip-plugin-jar-source`: the test target and its `plugin_jar` property |
| `plugins/assembly-checks/src/test/java/org/tzi/use/assemblychecks/AssemblyChecksIT.java` | `tests-zip-plugin-jar-source` |
| `use-assembly/release_entries_test.py` | `entries-*` |
| `use-assembly/BUILD.bazel` | `entries-*`, `tests-plugin-jar-left-out`, `tests-zip-plugin-jar-source`: `use_home` and `release_zip` |
| `plugins/TlaPlugin/BUILD.bazel` | `ep-*`, `checkstyle-*`, `provided-lombok-runtime`, `entries-lombok-in-plugin-jar`: the Error Prone options, `policy` and `gate_test`. `tests-it-class-as-unit`, `tests-tmpdir-unmapped`, `tests-plugin-jar-left-out`: the test targets |
| `plugins/TlaPlugin/checkstyle.xml` | `checkstyle-*` |
| `plugins/TlaPlugin/src/test/planted` | `ep-dropped-result`, `ep-unused-local`, `ep-unquoted-plugin`, `checkstyle-planted-violation`: the planted sources |
| `use-core/BUILD.bazel` | `entries-module-info-left-out`, `skew-junit-jupiter`, `jpms-*`, `tests-foreign-launcher`: the test targets |
| `use-core/src/main/java/module-info.java` | `jpms-exports-removed`, `jpms-requires-unknown`, `jpms-exports-empty-package` |
| `use-gui/BUILD.bazel` | `jpms-exports-removed`, `jpms-descriptor-in-jar` |
| `build/rules/junit.bzl` | `tests-empty-test-class`, `tests-skip-not-allowed`, `tests-foreign-launcher`: the `junit5_test` rule |
| `build/junit` | `tests-empty-test-class`, `tests-skip-not-allowed`: the runner and the working-folder script. `ci-*`: `tool_path.sh`, which gives the CI checks the build's JDK, interpreter and `jq` |
| `build/rules/use_home.bzl` | `tests-plugin-jar-left-out`: the USE home |
| `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/arch/ArchitectureTest.java` | `tests-archunit-empty-tree` |
| `plugins/use-skill-checks/BUILD.bazel` | `skew-exclusion-removed`, `tests-test-only-skew`: the `policy` target of a test-only module |
| `build/chunks.tsv` | `steps-chunk-body-dropped`, `steps-chunk-body-repeated`, `steps-chunks-not-regenerated`: the chunk ranges |
| `build/rules/tlc.bzl` | `steps-tlc-reruns-on-plugin-change`: the `TlcChunk` action. `ci-interpreter-off-path`: the launcher `PATH` of `tla_ci_test` |
| `prototypes/use-to-tla/ci/BUILD.bazel` | `steps-*`: the generated `chunk_<k>` targets and `chunk_coverage_test` |
| `prototypes/use-to-tla/BUILD.bazel` | `ci-use-home-dropped`, `ci-unlabelable-file`: the `data` of `tla_ci_test` |
| `.claude/skills/verify-tla-plugin-steps/steps_check.py` | `steps-chunk-body-dropped`: the count of 279 bodies |
| `.github/workflows/full.yml` | `shape-full-filter-removed`, `shape-bazelisk-sha-differs`: the `full` job |
| `ci/workflow_shape_test.py` | `shape-*`: the test that reads every workflow and `.bazelrc` |
| `.github/workflows/upstream-intake.yml` | `shape-upstream-maven`: the `pick` job |
| `ci/upstream-pom-sync.py` | `ci-pom-dropped-by-git-rm` |
| `ci/outside-bazel.tsv` | `shape-unlisted-run-line`, `shape-upstream-maven` |
| `ci/gate_levels.py` | `gate-full-without-row` |
| `ci/noop-build.sh` | `rerun-stamped-genrule` |
| `ci/writes-outside.sh` | `writes-hygiene-touch` |
| `ci/reproducible.sh` | `faults-reproducible-timestamp` |
| `ci/hygiene.sh` | `ci-git-session-link`, `writes-hygiene-touch` |
| `ci/check-role-split.sh` | `ci-git-role-split` |
| `ci/check-runners.sh` | `spawn-strategy-removed`: the runner check |
| `ci/lint.sh` | `ci-lint-unquoted-arg`, `ci-lint-unused-import` |
| `ci/actionlint.sh` | `ci-actionlint-bad-label` |
| `ci/links.sh` | `ci-links-dead-link` |
| `ci/BUILD.bazel` | `ci-*`, `shape-*`, `gate-full-without-row`: the tests and binaries of the CI checks, `//ci:upstream_pom_sync` included |
| `build/faults/faults.tsv` | `faults-bad-row`. The row `u7-pom-dropped.patch` plants the fault of `ci-pom-dropped-by-git-rm`. The row `u8-archived-url.patch` plants the fault of `buildgen-archived-url` in `//build/faults:all` |
| `build/faults/BUILD.bazel` | `faults-bad-row`: the runner target `//build/faults:all` |
| `build/faults/planted-fault.sh` | `faults-bad-row`: the runner |

The scope check covers the audit over every combination of six faults on the fixture
`tools/buildgen/fixtures/base`: a generated `BUILD.bazel` edited, `pom.xml` re-added, a
hand-written `BUILD.bazel` in a new package, a script that no target owns, an `[[uncovered]]`
glob that matches nothing, and a workflow line that names the archived repository. That is 64 trees.
For each tree with a fault, `check` prints exactly the
findings of the planted faults and exits 1. On the clean tree, `check` prints nothing and exits 0.

The scope check rests on these assumptions.

- It runs `buildgen.py` on the host `python3`, not on the hermetic interpreter. The journey
  `bootstrap-system-python` covers the interpreter.
- `fake_bazel.py` stands in for `bazel query`, as in the unit tests of `//tools/buildgen`. It lists
  the files that the model's source globs own. The `buildgen-*` journeys run the real
  `bazel query` on the real tree.
- The faults are combined on one fixture. A fault on another path or file kind is outside the
  scope. The unit tests in `tools/buildgen/check_test.py` cover the other rules one at a time.

Sync commit: `7cc4cef6`. Since `60ab65a8`, U5 regenerated `plugins/TlaPlugin/BUILD.bazel` with one new test target and added two TlaPlugin classes to `build/baseline/entries/TlaPlugin.jar.txt`; `//use-assembly:release_entries_test` and `bazel run //tools/buildgen -- check` pass on that commit, and no promise of this skill changed.

```sh
	git diff --stat 60ab65a8 -- tools/buildgen/buildgen.py tools/buildgen/fake_bazel.py tools/buildgen/fixtures/base build/model.toml .bazelrc MODULE.bazel build/BUILD.bazel build/probe .github/workflows/pr.yml build/java/BUILD.bazel build/ep_aquery.py build/rules/policy.bzl build/generated/expected.json build/baseline/entries build/generated/THIRD-PARTY.txt build/rules/fat_jar.bzl plugins/docs/bazel-migration/run/checks/reproducible.sh plugins/assembly-checks/BUILD.bazel plugins/assembly-checks/src/test/java/org/tzi/use/assemblychecks/AssemblyChecksIT.java use-assembly/release_entries_test.py use-assembly/BUILD.bazel plugins/TlaPlugin/BUILD.bazel plugins/TlaPlugin/checkstyle.xml plugins/TlaPlugin/src/test/planted use-core/BUILD.bazel use-core/src/main/java/module-info.java use-gui/BUILD.bazel build/rules/junit.bzl build/junit build/rules/use_home.bzl plugins/TlaPlugin/src/test/java/org/tzi/use/tla/arch/ArchitectureTest.java plugins/use-skill-checks/BUILD.bazel build/chunks.tsv build/rules/tlc.bzl prototypes/use-to-tla/ci/BUILD.bazel prototypes/use-to-tla/BUILD.bazel .claude/skills/verify-tla-plugin-steps/steps_check.py .github/workflows/full.yml ci/workflow_shape_test.py ci/outside-bazel.tsv ci/gate_levels.py ci/noop-build.sh ci/writes-outside.sh ci/reproducible.sh ci/hygiene.sh ci/check-role-split.sh ci/check-runners.sh ci/lint.sh ci/actionlint.sh ci/links.sh ci/BUILD.bazel build/faults/faults.tsv build/faults/BUILD.bazel build/faults/planted-fault.sh .github/workflows/upstream-intake.yml ci/upstream-pom-sync.py
```

When it shows a change, drive the journeys of the changed rows, then move the sync commit.

## Shown to fail

Measured on 2026-12-11 on `4600faff`. The scope check ran again on 2026-12-12 on `65304961` and on `5cec63a9`, with the same result. `tools/buildgen/buildgen.py` changed in between, and the scope check still passes.

| Check | Planted fault | Result | Proving line |
| --- | --- | --- | --- |
| Scope check, no fault | none | exit 0 in 5 s | `SCOPE PASS: 32/32 trees give exactly their planted findings` |
| Scope check, broken generator | `findings.append(("maven-file", rel, None))` replaced by `pass` in a scratch copy of `buildgen.py`, given with `--buildgen` | exit 1 | `SCOPE FAIL: 16/32 trees give exactly their planted findings`. The 16 failing trees are exactly those with `pom.xml`, each with `missing: buildgen check: maven-file: pom.xml` |

Each journey of the U1 and U2 table ran once with `scripts/run-journeys.sh` on `65304961`, with no fault in the checkout. The U3 journeys at the end of this table ran on `5cec63a9`. They are not rerun for U1 and U2 files, which no U3 journey covers.

| Journey | Result | Time |
| --- | --- | --- |
| `bootstrap-system-python` | `PASS` | 55 s |
| `buildgen-hand-edited-build-file` | `PASS` | 50 s |
| `buildgen-hand-written-java-library` | `PASS` | 56 s |
| `buildgen-pom-re-added` | `PASS` | 50 s |
| `buildgen-script-without-target` | `PASS` | 50 s |
| `lock-coordinate-removed` | `PASS` | 15 s |
| `lock-file-url` | `PASS` | 14 s |
| `lock-stale-module-lock` | `PASS` | 66 s |
| `lock-version-edited` | `PASS` | 22 s |
| `probe-processwrapper` | `PASS` | 14 s |
| `probe-declared-file-dropped` | `PASS` | 14 s |
| `probe-sandbox-off` | `PASS` | 15 s |
| `spawn-strategy-removed` | `PASS` | 355 s |
| `checkstyle-gate-test-rule-removed` | `PASS` | 72 s |
| `checkstyle-planted-violation` | `PASS` | 110 s |
| `entries-extra-package-info` | `PASS` | 22 s |
| `entries-module-info-left-out` | `PASS` | 37 s |
| `ep-aquery-no-param-files` | `PASS` | 49 s |
| `ep-aquery-no-plugin` | `PASS` | 51 s |
| `ep-dropped-result` | `PASS` | 56 s |
| `ep-gate-test-moved-off` | `PASS` | 18 s |
| `ep-lint-raw-type` | `PASS` | 50 s |
| `ep-test-sources-clean` | `PASS` | 14 s |
| `ep-unquoted-plugin` | `PASS` | 53 s |
| `ep-unused-local` | `PASS` | 55 s |
| `jpms-descriptor-in-jar` | `PASS` | 37 s |
| `jpms-exports-empty-package` | `PASS` | 40 s |
| `jpms-exports-removed` | `PASS` | 61 s |
| `jpms-requires-unknown` | `PASS` | 34 s |
| `provided-lombok-runtime` | `PASS` | 56 s |
| `skew-junit-jupiter` | `PASS` | 34 s |
| `skew-exclusion-removed` | `PASS` | 68 s |
| `tests-archunit-empty-tree` | `PASS` | 14 s |
| `tests-empty-test-class` | `PASS` | 20 s |
| `tests-foreign-launcher` | `PASS` | 14 s |
| `tests-it-class-as-unit` | `PASS` | 17 s |
| `tests-it-class-left-out` | `PASS` | 11 s |
| `tests-plugin-jar-left-out` | `PASS` | 14 s |
| `tests-skip-not-allowed` | `PASS` | 33 s |
| `tests-test-only-skew` | `PASS` | 41 s |
| `tests-tmpdir-unmapped` | `PASS` | 13 s |

The U4 journeys ran in one batch on `92f2d0e4`, on one output root, with `scripts/run-journeys.sh`. The two U2 journeys that the U4 test change touches ran in the same batch.

| Journey | Result | Time |
| --- | --- | --- |
| `entries-module-info-left-out` | `PASS` | 75 s |
| `entries-extra-package-info` | `PASS` | 64 s |
| `entries-lombok-in-plugin-jar` | `PASS` | 16 s |
| `entries-extra-zip-entry` | `PASS` | 45 s |
| `entries-bin-use-mode` | `PASS` | 23 s |
| `entries-optional-dep-leaks` | `PASS` | 25 s |
| `entries-timestamp-in-zip` | `PASS` | 455 s |
| `entries-layout-outside-root` | `PASS` | 13 s |
| `entries-third-party-hand-edit` | `PASS` | 45 s |
| `tests-zip-plugin-jar-source` | `PASS` | 15 s |

`entries-timestamp-in-zip` failed in the batch because the host ran out of disk. `reproducible.sh` keeps export a on disk while it builds export b. One cold build of the release zip writes about 2.5 GB, and the clone's own output root holds 1.5 GB. With 5.6 GB free, build b logged `No space left on device`, exited 1, and `reproducible.sh` never printed `FAIL: the two builds differ`. The `repro` helper of `scripts/lib-u4.sh` now copies the zip out, shuts the server down and deletes the output root and the disk cache, so one cold build is on disk at a time. The journey then passed twice in a row on its own, with `scripts/run-journeys.sh`, on `23e34592`. It needs about 4 GB of free disk at its peak.

`spawn-strategy-removed` builds `//...` twice, each time from a cold disk cache. It needs more than
2.3 GB of free disk. It ran alone, after a first batch lost its host. The other 33 journeys ran in
two batches of 21 and 12 journeys. The ten U3 journeys ran in one batch on one output root.
Each U3 journey first runs its control: the clean tree passes.

The test promises that no journey drives are listed in [tests](features/tests.md), under "Not driven
by a journey".

The U5 change touches covered files of earlier journeys: `build/model.toml`, `MODULE.bazel`, `build/BUILD.bazel`, `build/generated/expected.json`, `tools/buildgen/buildgen.py` and `.github/workflows/pr.yml`. The journeys of the changed rows ran in one batch on `71eea761` with `scripts/run-journeys.sh`, from a clean clone of that commit on one output root. All 17 pass. They are `ci-unlabelable-file`, the four `buildgen-*` journeys, the four `lock-*` journeys, `bootstrap-system-python`, `ep-gate-test-moved-off`, the four test journeys that read the generator, `entries-layout-outside-root` and `entries-third-party-hand-edit`.

| Journey | Result | Time |
| --- | --- | --- |
| `ci-unlabelable-file` | `PASS` | 13 s |
| `buildgen-hand-edited-build-file` | `PASS` | 89 s |
| `buildgen-hand-written-java-library` | `PASS` | 71 s |
| `buildgen-pom-re-added` | `PASS` | 69 s |
| `buildgen-script-without-target` | `PASS` | 53 s |
| `lock-coordinate-removed` | `PASS` | 13 s |
| `lock-file-url` | `PASS` | 12 s |
| `lock-stale-module-lock` | `PASS` | 55 s |
| `lock-version-edited` | `PASS` | 13 s |
| `bootstrap-system-python` | `PASS` | 35 s |
| `ep-gate-test-moved-off` | `PASS` | 17 s |
| `tests-it-class-left-out` | `PASS` | 10 s |
| `tests-skip-not-allowed` | `PASS` | 41 s |
| `skew-exclusion-removed` | `PASS` | 37 s |
| `tests-test-only-skew` | `PASS` | 36 s |
| `entries-layout-outside-root` | `PASS` | 10 s |
| `entries-third-party-hand-edit` | `PASS` | 33 s |

All eight U5 journeys pass through `scripts/run-journeys.sh`, each from a clean checkout. The last column gives the commit of each run.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `steps-chunk-body-dropped` | `PASS` | 43 s | `1430e9a7` |
| `steps-chunk-body-repeated` | `PASS` | 19 s | `1430e9a7` |
| `steps-chunks-not-regenerated` | `PASS` | 38 s | `1430e9a7` |
| `steps-broken-step-semantics` | `PASS` | 41 s | `1430e9a7` |
| `steps-tlc-reruns-on-plugin-change` | `PASS` | 40 s | `1430e9a7` |
| `ci-use-home-dropped` | `PASS` | 1013 s | `3655310d` |
| `ci-interpreter-off-path` | `PASS` | 1066 s | `3655310d` |
| `ci-unlabelable-file` | `PASS` | 13 s | `71eea761` |

At `1430e9a7`, `ci-use-home-dropped` and `ci-interpreter-off-path` failed their clean-tree control with `du: command not found`. The tool folder that `lib-u2.sh` builds from `CI_TOOLS` had no `du`. Commit `3655310d` added the rest of coreutils to `CI_TOOLS`, and both journeys then passed.

The U6 change touches covered files of earlier journeys: `build/model.toml`, `MODULE.bazel`, `build/junit`, `build/rules/junit.bzl`, `plugins/TlaPlugin/BUILD.bazel`, `prototypes/use-to-tla/BUILD.bazel`, `tools/buildgen/buildgen.py` and `.github/workflows/pr.yml`. The 22 journeys below ran in one batch of `run-journeys.sh` from a clean clone of the U6 head `9d246f83`, on one output root. They are the 17 journeys of the U5 batch and five more journeys of the test rule.

| Journey | Result | Time |
| --- | --- | --- |
| `ci-unlabelable-file` | `PASS` | 12 s |
| `buildgen-hand-edited-build-file` | `PASS` | 65 s |
| `buildgen-hand-written-java-library` | `PASS` | 50 s |
| `buildgen-pom-re-added` | `PASS` | 48 s |
| `buildgen-script-without-target` | `PASS` | 48 s |
| `lock-coordinate-removed` | `PASS` | 11 s |
| `lock-file-url` | `PASS` | 10 s |
| `lock-stale-module-lock` | `PASS` | 50 s |
| `lock-version-edited` | `PASS` | 14 s |
| `bootstrap-system-python` | `PASS` | 38 s |
| `ep-gate-test-moved-off` | `PASS` | 13 s |
| `tests-it-class-left-out` | `PASS` | 10 s |
| `tests-skip-not-allowed` | `PASS` | 37 s |
| `skew-exclusion-removed` | `PASS` | 67 s |
| `tests-test-only-skew` | `PASS` | 75 s |
| `entries-layout-outside-root` | `PASS` | 13 s |
| `entries-third-party-hand-edit` | `PASS` | 40 s |
| `tests-empty-test-class` | `PASS` | 22 s |
| `tests-foreign-launcher` | `PASS` | 11 s |
| `tests-tmpdir-unmapped` | `PASS` | 13 s |
| `tests-archunit-empty-tree` | `PASS` | 14 s |
| `tests-it-class-as-unit` | `PASS` | 12 s |

In the same batch, `tests-plugin-jar-left-out` failed with `the fault changed nothing`. U4 replaced the `plugins = [...]` line of `use_home` with `named_plugins`, and the journey still edited the old line. It has not passed since U4. It now deletes the TlaPlugin row of `named_plugins` and passes.

Seventeen of the 19 journeys of U6 ran from clean clones with `run-journeys.sh`, and all 17 pass at `1e672a60` or `f928f519`. `ci-git-session-link` and `writes-hygiene-touch` failed at `1e672a60`. `//ci:hygiene` refuses a tracked file that holds a session link, and the journey held one as a literal. Since `f928f519` the journey builds the link at run time, and both journeys passed there.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `tests-plugin-jar-left-out` | `PASS` | 20 s | `1e672a60` |
| `shape-mvn-readded` | `PASS` | 12 s | `1e672a60` |
| `shape-norun-validations` | `PASS` | 10 s | `1e672a60` |
| `shape-unlisted-run-line` | `PASS` | 17 s | `1e672a60` |
| `shape-container-removed` | `PASS` | 10 s | `1e672a60` |
| `shape-full-filter-removed` | `PASS` | 11 s | `1e672a60` |
| `shape-bazelrc-flag-removed` | `PASS` | 11 s | `1e672a60` |
| `shape-bazelisk-sha-differs` | `PASS` | 10 s | `1e672a60` |
| `ci-actionlint-bad-label` | `PASS` | 9 s | `1e672a60` |
| `ci-lint-unquoted-arg` | `PASS` | 12 s | `1e672a60` |
| `ci-lint-unused-import` | `PASS` | 12 s | `1e672a60` |
| `ci-links-dead-link` | `PASS` | 9 s | `1e672a60` |
| `ci-git-role-split` | `PASS` | 9 s | `1e672a60` |
| `ci-git-session-link` | `PASS` | 13 s | `f928f519` |
| `writes-hygiene-touch` | `PASS` | 12 s | `f928f519` |
| `gate-full-without-row` | `PASS` | 13 s | `1e672a60` |
| `rerun-stamped-genrule` | `PASS` | 73 s | `1e672a60` |
| `ci-download-sha-digit` | `PASS` | 54 s | `1e672a60` |

Not run through the skill at U6:

- `faults-bad-row` and `faults-reproducible-timestamp`. Each takes more than 15 minutes.
- `spawn-strategy-removed`. It builds `//...` twice from a cold cache, and `//...` now holds the 14 `TlcChunk` actions. It ran 19 minutes in a batch of the U6 head and was stopped before it finished, so it has no verdict. A direct run of its two extracted steps on `pr.yml` shows that the runner check, now `ci/check-runners.sh`, exits 1 and names `worker` for a summary with a worker and exits 0 for a sandbox-only summary.
- The other journeys of `build/model.toml`, `MODULE.bazel` and `tools/buildgen/buildgen.py` rows, among them the `ep-*`, `jpms-*`, `checkstyle-*`, `entries-*` and `steps-*` journeys that U6 does not touch.

The U7 change touches covered files of earlier journeys: `build/model.toml`, `.github/workflows/pr.yml`, `ci/BUILD.bazel`, `ci/outside-bazel.tsv`, `ci/workflow_shape_test.py`, `tools/buildgen/buildgen.py`, `tools/buildgen/fixtures/base` and `build/faults/faults.tsv`. The 30 journeys of those rows ran in one batch of `run-journeys.sh` from a clean clone of the U7 head `95e5f216`, on one output root. All 30 pass, and the scope check prints `SCOPE PASS: 32/32 trees give exactly their planted findings`. No journey drifted. The drift of U7 was in two prose lines of `features/outside-bazel.md`, which still named two workflows, and in the helper list of `scripts/run-journeys.sh`, which did not exclude `lib-u6.sh`.

The four U7 journeys ran in one batch of `run-journeys.sh` from a clean clone of `df051727`, on one output root. All four pass. `ci-pom-dropped-by-git-rm` runs `//ci:upstream_pom_sync` on the pick of `4561feb5`, so it needs the commit in the history of the checkout. It is an ancestor of the U7 head.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `ci-import-pom-unmapped` | `PASS` | 52s | `df051727` |
| `ci-pom-dropped-by-git-rm` | `PASS` | 16s | `df051727` |
| `shape-upstream-maven` | `PASS` | 18s | `df051727` |
| `buildgen-table-bad-blob` | `PASS` | 42s | `df051727` |
| `shape-mvn-readded` | `PASS` | 19s | `95e5f216` |
| `shape-norun-validations` | `PASS` | 21s | `95e5f216` |
| `shape-unlisted-run-line` | `PASS` | 13s | `95e5f216` |
| `shape-container-removed` | `PASS` | 13s | `95e5f216` |
| `shape-full-filter-removed` | `PASS` | 13s | `95e5f216` |
| `shape-bazelrc-flag-removed` | `PASS` | 13s | `95e5f216` |
| `shape-bazelisk-sha-differs` | `PASS` | 14s | `95e5f216` |
| `ci-actionlint-bad-label` | `PASS` | 12s | `95e5f216` |
| `ci-lint-unquoted-arg` | `PASS` | 14s | `95e5f216` |
| `ci-lint-unused-import` | `PASS` | 14s | `95e5f216` |
| `ci-links-dead-link` | `PASS` | 11s | `95e5f216` |
| `ci-git-role-split` | `PASS` | 10s | `95e5f216` |
| `ci-git-session-link` | `PASS` | 10s | `95e5f216` |
| `ci-download-sha-digit` | `PASS` | 71s | `95e5f216` |
| `gate-full-without-row` | `PASS` | 14s | `95e5f216` |
| `buildgen-hand-edited-build-file` | `PASS` | 60s | `95e5f216` |
| `buildgen-hand-written-java-library` | `PASS` | 53s | `95e5f216` |
| `buildgen-pom-re-added` | `PASS` | 51s | `95e5f216` |
| `buildgen-script-without-target` | `PASS` | 63s | `95e5f216` |
| `lock-coordinate-removed` | `PASS` | 17s | `95e5f216` |
| `lock-file-url` | `PASS` | 16s | `95e5f216` |
| `lock-stale-module-lock` | `PASS` | 68s | `95e5f216` |
| `lock-version-edited` | `PASS` | 13s | `95e5f216` |
| `bootstrap-system-python` | `PASS` | 37s | `95e5f216` |
| `tests-it-class-left-out` | `PASS` | 10s | `95e5f216` |
| `tests-skip-not-allowed` | `PASS` | 23s | `95e5f216` |
| `skew-exclusion-removed` | `PASS` | 36s | `95e5f216` |
| `tests-test-only-skew` | `PASS` | 36s | `95e5f216` |
| `entries-layout-outside-root` | `PASS` | 11s | `95e5f216` |
| `entries-third-party-hand-edit` | `PASS` | 37s | `95e5f216` |

`0e56caef` reworded the origin cell of the row `u7-pom-dropped.patch` in `build/faults/faults.tsv` after the batch of `95e5f216`. The cell is not read by `faults-bad-row`, which copies the first row.

Not run through the skill at U7:

- `faults-bad-row` and `faults-reproducible-timestamp`. Each takes more than 15 minutes. The row `u7-pom-dropped.patch` plants the fault of `ci-pom-dropped-by-git-rm` in `//build/faults:all`, which runs at the `full` level.
- `spawn-strategy-removed`. It builds `//...` twice from a cold cache and has had no verdict since U6.
- The other journeys of the `build/model.toml` and `tools/buildgen/buildgen.py` rows, among them the `ep-*`, `jpms-*`, `checkstyle-*`, `entries-*` and `steps-*` journeys that U7 does not touch.

The U8 change touches covered files of earlier journeys: `MODULE.bazel`, `build/model.toml`, `build/faults/faults.tsv` and `tools/buildgen/buildgen.py`. The new journey and 17 journeys of those rows ran in one batch of `run-journeys.sh` from a clean clone of `8638808f`, on one output root. All 18 pass, and the scope check prints `SCOPE PASS: 64/64 trees give exactly their planted findings` in a few seconds. The journey `buildgen-archived-url` puts the archived URL back in both files. It checks three things. The clean tree passes. `check` exits 1 with the `archived-repo` line of each file. The restored tree passes again.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `buildgen-archived-url` | `PASS` | 90s | `8638808f` |
| `buildgen-hand-edited-build-file` | `PASS` | 68s | `8638808f` |
| `buildgen-hand-written-java-library` | `PASS` | 61s | `8638808f` |
| `buildgen-pom-re-added` | `PASS` | 61s | `8638808f` |
| `buildgen-script-without-target` | `PASS` | 58s | `8638808f` |
| `buildgen-table-bad-blob` | `PASS` | 32s | `8638808f` |
| `lock-coordinate-removed` | `PASS` | 14s | `8638808f` |
| `lock-file-url` | `PASS` | 12s | `8638808f` |
| `lock-stale-module-lock` | `PASS` | 56s | `8638808f` |
| `lock-version-edited` | `PASS` | 16s | `8638808f` |
| `bootstrap-system-python` | `PASS` | 40s | `8638808f` |
| `ci-download-sha-digit` | `PASS` | 79s | `8638808f` |
| `tests-it-class-left-out` | `PASS` | 12s | `8638808f` |
| `tests-skip-not-allowed` | `PASS` | 30s | `8638808f` |
| `skew-exclusion-removed` | `PASS` | 46s | `8638808f` |
| `tests-test-only-skew` | `PASS` | 45s | `8638808f` |
| `entries-layout-outside-root` | `PASS` | 13s | `8638808f` |
| `entries-third-party-hand-edit` | `PASS` | 46s | `8638808f` |

Not run through the skill at U8:

- `faults-bad-row` and `faults-reproducible-timestamp`. Each takes more than 15 minutes. The row `u8-archived-url.patch` plants the fault of `buildgen-archived-url` in `//build/faults:all`, which runs at the `full` level.
- `spawn-strategy-removed`. It builds `//...` twice from a cold cache and has had no verdict since U6.
- The other journeys of the `build/model.toml` and `tools/buildgen/buildgen.py` rows, among them the `ep-*`, `jpms-*`, `checkstyle-*`, `entries-*` and `steps-*` journeys that U8 does not touch.

The fix `077de77f` makes `ci/upstream-pom-sync.py` skip a pick line whose commit is in neither the fork nor upstream main. `ci-pom-dropped-by-git-rm` ran with `scripts/run-journeys.sh` from a clean clone of `077de77f`.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `ci-pom-dropped-by-git-rm` | `PASS` | 20s | `077de77f` |

The U9 change to `ci/workflow_shape_test.py` adds one rule to the tag-filter promise. A `bazel test` line of `release.yml` may now carry a tag filter, and every workflow must keep the host tests out of the sandbox (`-host`) or run them with `--config=host --test_tag_filters=host` and `U1_SOURCE_ROOT`. No promise of a journey changed, so the journeys and the feature map stay as they are. The unit test of `1915d6b2` plants the new fault. The eight `shape-*` journeys ran with `scripts/run-journeys.sh` from a clean clone of `1dc4293e`, on one output root. All eight pass. The sync commit moves to `1dc4293e`.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `shape-mvn-readded` | `PASS` | 20s | `1dc4293e` |
| `shape-norun-validations` | `PASS` | 13s | `1dc4293e` |
| `shape-unlisted-run-line` | `PASS` | 13s | `1dc4293e` |
| `shape-container-removed` | `PASS` | 12s | `1dc4293e` |
| `shape-full-filter-removed` | `PASS` | 13s | `1dc4293e` |
| `shape-bazelrc-flag-removed` | `PASS` | 14s | `1dc4293e` |
| `shape-bazelisk-sha-differs` | `PASS` | 13s | `1dc4293e` |
| `shape-upstream-maven` | `PASS` | 13s | `1dc4293e` |

The strict Java deps change (issue #196) touches covered files: `.github/workflows/pr.yml`, `build/ep_aquery.py`, `build/faults/faults.tsv`, `build/java/BUILD.bazel`, `build/model.toml`, `tools/buildgen/buildgen.py` and the `BUILD.bazel` files of use-core, use-gui, TlaPlugin, assembly-checks and use-skill-checks. The toolchain now uses the full JavaBuilder with strict Java deps, and the model carries declared dependencies and a `classifiers` key. The 41 journeys below ran in one batch of `run-journeys.sh` from the clone of `1dc4293e`, on one output root. They are the `ep-*`, `checkstyle-*`, `jpms-*`, `skew-*`, `shape-*`, `buildgen-*` and `tests-*` journeys of those rows, `provided-lombok-runtime`, `entries-lombok-in-plugin-jar`, `entries-module-info-left-out` and `ci-pom-dropped-by-git-rm`. The scope check prints `SCOPE PASS: 64/64 trees give exactly their planted findings`. 39 journeys passed in the batch.

Two journeys drifted, because the full JavaBuilder prints javac diagnostics differently from the Vanilla builder. Both are fixed in the skill and passed with `run-journeys.sh` on a clone that held the two fixes and no other change.

- `ep-lint-raw-type` expected `RawProbe.java:7: warning: ... raw type`. The build now prints `RawProbe.java:7: error: [rawtypes] found raw type`, followed by `warnings found and -Werror specified`.
- `ep-unquoted-plugin` expected the unquoted build to compile the planted source. The full JavaBuilder reads the split `-Xep` flags, so the unquoted build refuses `DropsResult.java` with `[CheckReturnValue]` too. The journey now expects the refusal in both forms. The quotes no longer decide whether the check runs.

| Journey | Result | Time | Commit |
| --- | --- | --- | --- |
| `ep-aquery-no-param-files` | `PASS` | 57s | `1dc4293e` |
| `ep-aquery-no-plugin` | `PASS` | 49s | `1dc4293e` |
| `ep-dropped-result` | `PASS` | 54s | `1dc4293e` |
| `ep-gate-test-moved-off` | `PASS` | 16s | `1dc4293e` |
| `ep-test-sources-clean` | `PASS` | 11s | `1dc4293e` |
| `ep-unused-local` | `PASS` | 53s | `1dc4293e` |
| `ep-lint-raw-type` | `PASS` | 60s | fixes |
| `ep-unquoted-plugin` | `PASS` | 54s | fixes |
| `checkstyle-gate-test-rule-removed` | `PASS` | 16s | `1dc4293e` |
| `checkstyle-planted-violation` | `PASS` | 53s | `1dc4293e` |
| `provided-lombok-runtime` | `PASS` | 54s | `1dc4293e` |
| `entries-lombok-in-plugin-jar` | `PASS` | 20s | `1dc4293e` |
| `entries-module-info-left-out` | `PASS` | 41s | `1dc4293e` |
| `jpms-descriptor-in-jar` | `PASS` | 34s | `1dc4293e` |
| `jpms-exports-empty-package` | `PASS` | 34s | `1dc4293e` |
| `jpms-exports-removed` | `PASS` | 53s | `1dc4293e` |
| `jpms-requires-unknown` | `PASS` | 32s | `1dc4293e` |
| `skew-junit-jupiter` | `PASS` | 31s | `1dc4293e` |
| `skew-exclusion-removed` | `PASS` | 70s | `1dc4293e` |
| `tests-test-only-skew` | `PASS` | 43s | `1dc4293e` |
| `tests-zip-plugin-jar-source` | `PASS` | 19s | `1dc4293e` |
| `tests-foreign-launcher` | `PASS` | 14s | `1dc4293e` |
| `tests-it-class-as-unit` | `PASS` | 15s | `1dc4293e` |
| `tests-tmpdir-unmapped` | `PASS` | 14s | `1dc4293e` |
| `tests-plugin-jar-left-out` | `PASS` | 14s | `1dc4293e` |
| `tests-archunit-empty-tree` | `PASS` | 18s | `1dc4293e` |
| `shape-mvn-readded` | `PASS` | 15s | `1dc4293e` |
| `shape-norun-validations` | `PASS` | 12s | `1dc4293e` |
| `shape-unlisted-run-line` | `PASS` | 12s | `1dc4293e` |
| `shape-container-removed` | `PASS` | 13s | `1dc4293e` |
| `shape-full-filter-removed` | `PASS` | 13s | `1dc4293e` |
| `shape-bazelrc-flag-removed` | `PASS` | 13s | `1dc4293e` |
| `shape-bazelisk-sha-differs` | `PASS` | 14s | `1dc4293e` |
| `shape-upstream-maven` | `PASS` | 13s | `1dc4293e` |
| `ci-pom-dropped-by-git-rm` | `PASS` | 11s | `1dc4293e` |
| `buildgen-hand-edited-build-file` | `PASS` | 63s | `1dc4293e` |
| `buildgen-hand-written-java-library` | `PASS` | 55s | `1dc4293e` |
| `buildgen-pom-re-added` | `PASS` | 56s | `1dc4293e` |
| `buildgen-script-without-target` | `PASS` | 58s | `1dc4293e` |
| `buildgen-table-bad-blob` | `PASS` | 29s | `1dc4293e` |
| `buildgen-archived-url` | `PASS` | 61s | `1dc4293e` |

Not run through the skill for #196:

- `faults-bad-row` and `faults-reproducible-timestamp`. Each takes more than 15 minutes. The rows `sd-strict-lombok` and `sd-strict-guava` of `build/faults/faults.tsv` plant the two strict-deps faults in `//build/faults:all`, which runs at the `full` level.
- `spawn-strategy-removed`. It builds `//...` twice from a cold cache and has had no verdict since U6.
- The other journeys of the `build/model.toml` and `tools/buildgen/buildgen.py` rows, among them the `entries-*` and `steps-*` journeys that the dependency change does not touch.

The U10 change to `build/rules/tlc.bzl` (commit `415f6c62`) moves the two USE jars that the `tla_ci_test` launcher links into the fork tree from `use-core/target` and `use-gui/target` to `bazel-bin/use-assembly/use_home/lib`, where the U10 scripts look for them. The `TlcChunk` action and the launcher `PATH` stay as they were, so no promise of `steps-tlc-reruns-on-plugin-change` or `ci-interpreter-off-path` changed. `//prototypes/use-to-tla:tla_ci_test` passes on that commit. The sync commit moves to `415f6c62`.
