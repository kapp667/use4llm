---
name: verify-build
description: Check the promises of the Maven build and the CI workflows of this repository. A change selects only the modules it reaches, a failing check fails verdict, a check with zero cases fails, a build writes only under target/, a rerun with no change does no work, and every CI action outside Maven is listed. Use when ci/verification-sync.sh marks verify-build STALE, and then only for the promises whose covered files changed.
---

# Verify the build

The skill checks the Maven reactor, driven with `./mvnw -o`, and the six workflows under
`.github/workflows/`. CI never runs this skill. CI runs the checks that the feature map cites.

## Cost rules

These rules are the owner's decision of 2026-12-11. They keep the skill cheaper than the work
that Maven saves.

- Each promise has one planted fault, the cheapest that can fail it.
- When a CI check already proves a promise, the feature file cites that check. Do not drive that
  promise by hand.
- Run the skill only when `ci/verification-sync.sh` prints `STALE verify-build`. Drive only the
  promises whose covered files are in that line. There is no calendar run.
- When no covered file changed, do nothing.

## Launch

There is no server. The build runs offline.

1. Fill the local Maven repository once, as `ci/lead-gate.sh` does. Without it, `./mvnw -o`
   fails on the first missing artifact.
2. Work in a scratch git worktree of the commit under test. A planted fault never goes on a
   shared branch.

## Doctor

Run this command from the checkout. It must exit 0 and list `use-plugin-tla-checks` in the
reactor summary.

```sh
	./mvnw -o -B -P checks -pl plugins/TlaPlugin -am -amd validate
```

Then run `bash ci/verification-sync.sh`. The `verify-build` line names the covered files that
changed since the sync commit.

## Drive

1. Read the `STALE verify-build` line. Map each file in it to its promises with the coverage
   record below.
2. Open the feature file of each such promise in [the feature map](features/README.md).
3. Run its planted fault. Revert the fault after it fails.
4. Run the promise again on the unchanged tree. It must pass.

## Evidence

- Keep the Maven log of each run. Proof is a log line or a report file, as each feature file
  names it.
- Record the command, the exit code and the proving line in `## Shown to fail` below.
- Move the sync commit to the commit you checked, in the same commit as the record.

## Cleanup

- Remove the scratch worktree with `git worktree remove`.
- `scripts/incremental.sh` removes its own copy on exit and keeps its logs in the folder that
  its last line prints.
- Keep the logs that you cite until the pull request merges.

## Helpers

- `scripts/incremental.sh <checkout> [log dir]` drives the promise
  [a rerun does no work](features/rerun-does-no-work.md) and the use-core part of
  [writes stay under target/](features/writes-under-target.md). It builds a copy of the
  checkout, so an uncommitted fault is tested. It exits 0 on ALL PASS, 1 on SOME FAIL, and 2
  with `REFUSE:` when an input is missing. It takes about 4 minutes on 4 cores.

## Coverage record

| File | Covered part |
| --- | --- |
| `pom.xml` | All six promises: the module list and the `checks` profile |
| `*/pom.xml` | Rerun does no work, writes stay under target/, a failing check fails verdict, zero cases fail |

Sync commit: `024d62bd`. To see what changed since then, run this command.

```sh
	git diff --stat 024d62bd -- pom.xml '*/pom.xml'
```

When it shows a change, drive the promises of the changed rows, then move the sync commit.

## Shown to fail

Measured on 2026-12-11, 4 cores, the faults on `ce4e325a` and the no-fault run on its parent
`a651a03e`, with `scripts/incremental.sh`. Each fault
was planted in a scratch worktree from `685ff230^`, the parent of the commit that fixed it. The
logs are `inc-pass`, `inc-pom` and `inc-arch`.

| Promise | Planted fault | Result | Proving line |
| --- | --- | --- | --- |
| A rerun does no work | `git checkout 685ff230^ -- use-core/pom.xml` | exit 1, `SOME FAIL`, 205 s | `FAIL C1 ... compiles=4 nothing-to-compile=0` and `FAIL C3 ... grammars=[Generator.g OCL.g ShellCommand.g Soil.g TestSuite.g USE.g ]` |
| Writes stay under target/ | the four ArchUnit tests from `685ff230^` | exit 1, `SOME FAIL`, 159 s | `FAIL C4 ... reports under target/=no files outside target/: [./docs/archunit-results/cycles-current-failure-report.txt ...]` |
| Both, no fault | none | exit 0, `ALL PASS`, 180 s | `PASS` for C1, C2, C3, C4 and C6 |
| Both, no fault, after lot D2 (#118, #126) changed `use-core/pom.xml` and `use-gui/pom.xml` | none | exit 0, `ALL PASS`, 265 s, on `f959933e` | `PASS` for C1 to C4, C6 and C7 |
| Both, no fault, after lot D1 (#88, #94) pinned the root `pom.xml` plugins | none | exit 0, `ALL PASS`, 247 s, on `024d62bd` | `PASS` for C1 to C4, C6 and C7 |

Each fault failed only its own claims. The POM fault left C2, C4 and C6 at `PASS`. The ArchUnit
fault left C1, C2, C3 and C6 at `PASS`.

The four promises that a CI check proves are not driven here. The feature map cites each check. The coverage record leaves out `.github/workflows/`, because only those four promises depend on the workflows, and their CI checks rerun on every pull request.
