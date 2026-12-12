# Build verification map

This folder has one file per promise of the Bazel build and the CI workflow. Read the file of a
promise before you drive it.

## Baseline preconditions

- A committed checkout of the commit under test. The journeys clone its `HEAD` and refuse a
  checkout with uncommitted changes.
- `bazelisk` on `PATH`, network access to the Bazel Central Registry and Maven Central, and the
  Linux sandbox. The CI container runs with `--privileged`.
- About 2 GB of free disk for every journey except `spawn-strategy-removed`, which needs more than
  2.3 GB. `scripts/run-journeys.sh` deletes the run's output root at the end.
- No other journey runs on the same `VERIFY_BUILD_ROOT`. The lock in `scripts/lib.sh` refuses a
  second one.

## Proof and skip reporting

- Proof is the journey's `PASS: <name>` line and exit 0, kept in the log that
  `scripts/run-journeys.sh` writes.
- A promise marked "not checked at the U1 head" has no journey. Its file names the unit that
  restores it. Report it as not checked. Do not report it as passing.
- When you cannot drive a journey, report the command you tried and the unmet precondition.

## Features

Checked at the U1 head:

- [The generator audit refuses every hand change to the build](buildgen-audit.md). Four journeys
  and one scope check.
- [The dependency locks cannot drift in silence](lock-integrity.md). Four journeys.
- [Every action runs in the hermetic Linux sandbox](sandbox.md). Four journeys.
- [The generator runs on the hermetic Python toolchain](toolchains.md). One journey.

Not checked at the U1 head:

- [Zero cases fail](zero-cases.md). U3 restores it.
- [Writes stay inside the build's output](writes-under-target.md). U6 restores it.
- [A rerun does no work](rerun-does-no-work.md). U6 restores it.
- [A failing check fails verdict](verdict-fails.md). U6 restores it.
- [Every CI action outside the build is listed](outside-maven.md). U6 restores it.
