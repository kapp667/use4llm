---
name: verify-build
description: Check the promises of the Bazel build and the CI workflow of this repository. The generator audit refuses every hand change to the build. The dependency locks cannot drift. Every action runs in the hermetic Linux sandbox. The generator runs on the hermetic Python toolchain. The build keeps Error Prone, lint, JPMS descriptors and Checkstyle. The jar entries match the Maven base. Provided jars stay off the runtime classpath. The pinned versions hold. Use when ci/verification-sync.sh marks verify-build STALE, and then only for the promises whose covered files changed.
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
2. Set `VERIFY_BUILD_ROOT` to a folder on a disk with about 2 GB free. The default is
   `${TMPDIR:-/tmp}/verify-build`.
3. Optional. Set `VERIFY_BUILD_CI_PATH` to a folder that holds the tools a build action needs, with no
   `java`, `python3` or compiler, as the CI container does. The Error Prone, JPMS, jar-entries,
   Checkstyle, provided-scope and version-skew journeys build with that folder as their whole `PATH`.
   When it is unset, `scripts/lib-u2.sh` links the tools named in its `CI_TOOLS` list into a folder
   under the run's work folder.

## Doctor

Run this command. It must print `SCOPE PASS: 32/32 trees give exactly their planted findings` and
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

	With no journey named, the script runs all 34 journeys. Each journey prints `PASS: <name>` and exits 0 when the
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
- `scripts/run-journeys.sh <log dir> [journey.sh ...]` runs journeys one after the other on one
  output root. It exits 0 on `ALL PASS` and 1 on `SOME FAIL`.
- `scripts/buildgen_audit_scope.py <checkout> [--buildgen <buildgen.py>]` runs the scope check.
  It drives the `buildgen.py` of the checkout, or the one given, with `fake_bazel.py` of the
  checkout as `bazel`. It exits 0 on `SCOPE PASS`, 1 on `SCOPE FAIL`, and 2 with `REFUSE:` when
  an input is missing.

## Coverage record

| File | Covered part |
| --- | --- |
| `tools/buildgen/buildgen.py` | The audit of `check`: the scope check and the `buildgen-*` journeys |
| `tools/buildgen/fake_bazel.py` | The `bazel query` stand-in of the scope check |
| `tools/buildgen/fixtures/base` | The fixture of the scope check |
| `build/model.toml` | Every journey: the generated `BUILD.bazel` files, `MODULE.bazel` and the `[[uncovered]]` rows |
| `.bazelrc` | `probe-*`, `spawn-strategy-removed`, `bootstrap-system-python`, `lock-stale-module-lock` |
| `MODULE.bazel` | `lock-*`, `bootstrap-system-python` |
| `build/BUILD.bazel` | `lock-coordinate-removed`, `lock-file-url`: the target `//build:lock_complete_test` |
| `build/probe` | `probe-*`: the target `//build/probe:undeclared_read_test` |
| `.github/workflows/pr.yml` | `spawn-strategy-removed`: the build step and the runner check |
| `build/java/BUILD.bazel` | `ep-jvm-opts-empty`, `ep-aquery-default-builder`: the Error Prone plugin target, the builder and `jvm_opts` |
| `build/ep_aquery.py` | `ep-aquery-*`: the check of the Javac actions |
| `build/rules/policy.bzl` | `jpms-*`, `checkstyle-*`, `provided-lombok-runtime`, `skew-junit-jupiter`: the module, Checkstyle and classpath checks |
| `build/generated/expected.json` | `ep-gate-test-moved-off` |
| `build/baseline/entries` | `entries-*`: the Maven jar entry lists |
| `use-assembly/release_entries_test.py` | `entries-*` |
| `use-assembly/BUILD.bazel` | `entries-*` |
| `plugins/TlaPlugin/BUILD.bazel` | `ep-*`, `checkstyle-*`, `provided-lombok-runtime`: the Error Prone options, `policy` and `gate_test` |
| `plugins/TlaPlugin/checkstyle.xml` | `checkstyle-*` |
| `plugins/TlaPlugin/src/test/planted` | `ep-dropped-result`, `ep-unused-local`, `ep-unquoted-plugin`, `checkstyle-planted-violation`: the planted sources |
| `use-core/BUILD.bazel` | `entries-module-info-left-out`, `skew-junit-jupiter`, `jpms-*` |
| `use-core/src/main/java/module-info.java` | `jpms-exports-removed`, `jpms-requires-unknown`, `jpms-exports-empty-package` |
| `use-gui/BUILD.bazel` | `jpms-exports-removed`, `jpms-descriptor-in-jar` |

The scope check covers the audit over every combination of five faults on the fixture
`tools/buildgen/fixtures/base`: a generated `BUILD.bazel` edited, `pom.xml` re-added, a
hand-written `BUILD.bazel` in a new package, a script that no target owns, and an `[[uncovered]]`
glob that matches nothing. That is 32 trees. For each tree with a fault, `check` prints exactly the
findings of the planted faults and exits 1. On the clean tree, `check` prints nothing and exits 0.

The scope check rests on these assumptions.

- It runs `buildgen.py` on the host `python3`, not on the hermetic interpreter. The journey
  `bootstrap-system-python` covers the interpreter.
- `fake_bazel.py` stands in for `bazel query`, as in the unit tests of `//tools/buildgen`. It lists
  the files that the model's source globs own. The `buildgen-*` journeys run the real
  `bazel query` on the real tree.
- The faults are combined on one fixture. A fault on another path or file kind is outside the
  scope. The unit tests in `tools/buildgen/check_test.py` cover the other rules one at a time.

Sync commit: `65304961`. To see what changed since then, run this command.

```sh
	git diff --stat 65304961 -- tools/buildgen/buildgen.py tools/buildgen/fake_bazel.py tools/buildgen/fixtures/base build/model.toml .bazelrc MODULE.bazel build/BUILD.bazel build/probe .github/workflows/pr.yml build/java/BUILD.bazel build/ep_aquery.py build/rules/policy.bzl build/generated/expected.json build/baseline/entries use-assembly/release_entries_test.py use-assembly/BUILD.bazel plugins/TlaPlugin/BUILD.bazel plugins/TlaPlugin/checkstyle.xml plugins/TlaPlugin/src/test/planted use-core/BUILD.bazel use-core/src/main/java/module-info.java use-gui/BUILD.bazel
```

When it shows a change, drive the journeys of the changed rows, then move the sync commit.

## Shown to fail

Measured on 2026-12-11 on `4600faff`. The scope check ran again on 2026-12-12 on `65304961` with the same result. Its code is unchanged since then.

| Check | Planted fault | Result | Proving line |
| --- | --- | --- | --- |
| Scope check, no fault | none | exit 0 in 5 s | `SCOPE PASS: 32/32 trees give exactly their planted findings` |
| Scope check, broken generator | `findings.append(("maven-file", rel, None))` replaced by `pass` in a scratch copy of `buildgen.py`, given with `--buildgen` | exit 1 | `SCOPE FAIL: 16/32 trees give exactly their planted findings`. The 16 failing trees are exactly those with `pom.xml`, each with `missing: buildgen check: maven-file: pom.xml` |

Each journey ran once with `scripts/run-journeys.sh` on `65304961`, with no fault in the checkout.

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
| `entries-pending-u4` | `PASS` | 25 s |
| `ep-aquery-default-builder` | `PASS` | 33 s |
| `ep-aquery-no-param-files` | `PASS` | 49 s |
| `ep-aquery-no-plugin` | `PASS` | 51 s |
| `ep-dropped-result` | `PASS` | 56 s |
| `ep-gate-test-moved-off` | `PASS` | 18 s |
| `ep-jvm-opts-empty` | `PASS` | 66 s |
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

`spawn-strategy-removed` builds `//...` twice, each time from a cold disk cache. It needs more than
2.3 GB of free disk. It ran alone, after a first batch lost its host. The other 33 journeys ran in
two batches of 21 and 12 journeys.

The case `exclusion-removed` of [version-skew](features/version-skew.md) is not checked at the U2 head.
