# Build verification map

This folder has one file per promise of the Bazel build and the CI workflow. Read the file of a
promise before you drive it.

## Baseline preconditions

- A committed checkout of the commit under test. The journeys clone its `HEAD` and refuse a
  checkout with uncommitted changes.
- `bazelisk` on `PATH`, network access to the Bazel Central Registry and Maven Central, and the
  Linux sandbox. The CI container runs with `--privileged`.
- The journeys of Error Prone, JPMS, jar entries, Checkstyle, provided scope, version skew, tests,
  the release zip, the steps chunks and the prototype CI build with the `PATH` of the CI container.
  That `PATH` has no `java`, `python3` or compiler. Set `VERIFY_BUILD_CI_PATH` to a folder with that
  `PATH`. When it is unset, `scripts/lib-u2.sh` makes one.
- About 2 GB of free disk for every journey except `spawn-strategy-removed`, which needs more than
  2.3 GB, and `entries-timestamp-in-zip`, which needs about 4 GB at its peak. One cold zip build
  takes 2.5 GB beside the 1.5 GB output root of the clone. `scripts/run-journeys.sh` deletes the run's
  output root at the end.
- No other journey runs on the same `VERIFY_BUILD_ROOT`. The lock in `scripts/lib.sh` refuses a
  second one.

## Proof and skip reporting

- Proof is the journey's `PASS: <name>` line and exit 0, kept in the log that
  `scripts/run-journeys.sh` writes.
- A promise or a case marked "not checked at the U1 head" has no
  journey. Its file names the unit that restores it. Report it as not checked. Do not report it as
  passing.
- When you cannot drive a journey, report the command you tried and the unmet precondition.

## Features

These features are checked at the U8 head:

- [The generator audit refuses every hand change to the build](buildgen-audit.md). Six journeys and one scope
  check. The journey `buildgen-table-bad-blob` is new at U7 and `buildgen-archived-url` is new at U8. The
  scope check has six faults.

These features are checked at the U7 head:

- [The CI checks are tests and binaries of the build](ci-checks.md). Nine journeys.
  Actionlint, the download checksum, the role split, commit hygiene, links, shellcheck, ruff, the import of an
  upstream POM change and the sync check for a dropped one.
- [Every CI action outside Bazel is listed, and the workflows keep their shape](outside-bazel.md).
  Eight journeys on `//ci:workflow_shape_test`.

These features are checked at the U6 head:

- [Every test has one gate level](gate-levels.md). One journey.
- [Every planted fault is caught, and the release zip is reproducible](faults.md). Two journeys.
- [A rerun does no work](rerun-does-no-work.md). One journey.
- [The job writes nothing outside Bazel's output tree](writes-outside.md). One journey.
- [A failing check fails verdict](verdict-fails.md). No journey. The shape test reads the job.

Checked at the U5 head:

- [The steps check runs in cached chunks](steps-chunks.md). Five journeys. They cover the chunk
  ranges, the generated chunk targets, the cache key of the TLC action and the failure of a broken
  step.
- [The prototype CI runs as one Bazel test](prototype-ci.md). Three journeys. They cover the USE home
  input, the interpreter on the launcher `PATH` and the file names that a label accepts.

Checked at the U4 head:

- [Jar entries match the Maven base](jar-entries.md). Nine journeys. The release zip, its jars, its
  modes, its third-party list and its reproducibility.
- [Every Maven test runs under Bazel](tests.md). Ten journeys. The case `zip-plugin-jar-source` is new.
- [Zero cases fail](zero-cases.md). Covered by the journey `empty-test-class` of `tests.md`.

Checked at the U2 head:

- [The build keeps Error Prone and lint](error-prone.md). Eight journeys.
- [The build keeps JPMS descriptors](jpms.md). Four journeys.
- [The build keeps Checkstyle](checkstyle.md). Two journeys.
- [Provided jars stay off the runtime classpath](provided-scope.md). One journey.
- [Pinned versions hold](version-skew.md). Two journeys. U3 restores the case
  `exclusion-removed`.

Checked at the U1 head:

- [The dependency locks cannot drift in silence](lock-integrity.md). Four journeys.
- [Every action runs in the hermetic Linux sandbox](sandbox.md). Four journeys.
- [The generator runs on the hermetic Python toolchain](toolchains.md). One journey.

U7 adds four journeys: the import of an upstream POM change, the sync check for a dropped change, a Maven call in
`upstream-intake.yml` and a bad row of the `upstream_pom` table.

U8 adds one journey: the archived URL of `tla2tools.jar` put back in `build/model.toml` and `MODULE.bazel`.

U6 restored the four features that were not checked at the U1 head: writes outside the output tree,
a rerun that does no work, the listed CI actions, and a failing check that fails `verdict`.
