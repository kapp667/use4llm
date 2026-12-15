---
name: verify-build-orchestration
description: Check that this repository's Bazel build gives a true verdict at the cost of the change, against the official Bazel 8.4.2 documentation. A change reruns only the tests that read it, and its verdict waits for no test longer than 300 s. Each test's timeout fits its CI time. A test outside the sandbox is never cached, and an undeclared input fails in the sandbox. A check that ignores the diff has a declared moment and reason. No test or planted fault of the base is lost. --test_filter and shard_count reach the JUnit runner. Every test has one gate-level tag. A rerun does no work, and a cached result equals a clean run. The build definition is generated. Use when ci/verification-sync.sh prints STALE verify-build-orchestration, and on the log of each Full run for the journeys that read CI times.
---

# Verify the build orchestration

The goal is that a green Bazel build is a true verdict, and that a small change gets that verdict
in the time its own tests take. The reference is the official documentation that
`.claude/skills/bazel-reference/SKILL.md` routes to. Read that skill before you change a journey or
a feature file. CI never runs this skill.

## Promises

Each property of the build is one or more promises. Each promise has one journey and one planted
fault, or cites the CI check that proves it. The Guard column says whether CI refuses a regression
on its own. A promise with no guard holds only while someone runs this skill.

| Property | Promise | Journey or proof | Guard |
| --- | --- | --- | --- |
| A change reruns only what depends on it | [`rerun-scope`](features/granularity.md#rerun-scope): the tests whose runfiles hold a probe file match `scripts/rerun-scope.tsv` | `scripts/reruns.sh scope` | None |
| | [`granularity-upward-edge`](features/granularity.md#granularity-upward-edge): a plugin change reaches no `//use-core` target | `scripts/granularity.sh` | None |
| A green tells the truth | [`undeclared-read`](features/hermetic-inputs.md): an undeclared input fails in the sandbox | Row `u1-probe-declared-file.patch` | CI |
| | [`unsandboxed-is-uncached`](features/hermetic-inputs.md#unsandboxed-is-uncached): a test outside the sandbox carries `external` | `scripts/test-tags.sh unsandboxed` | None |
| | [Cache correctness](features/cache-correctness.md): a rerun does no work, and a cached result equals a clean run | Rows `u6-second-build.patch`, `u4-timestamp.patch` | CI |
| | [`filter-and-shard`](features/filter-and-shard.md): `--test_filter` and `shard_count` reach the runner | `scripts/filter-and-shard.sh` | None |
| The wait follows the size of the change | [`wait-per-change`](features/granularity.md#wait-per-change): no test that a probe reaches ran longer than 300 s | `scripts/reruns.sh wait <log>` | None |
| | [`size-fits-ci`](features/test-size-timeout.md#size-fits-ci): each test's CI time fits its timeout, with a 20% margin | `scripts/durations.sh <log>` | None |
| | [`test-size-too-big`](features/test-size-timeout.md#test-size-too-big): Bazel warns on a test sized too big | `scripts/test-timeouts.sh` | None |
| No guarantee is lost | [`no-lost-guarantee`](features/no-lost-guarantee.md): every test and planted fault of the base is kept | `scripts/no-lost-guarantee.sh [base]` | None |
| A check that ignores the diff runs at a declared moment | [`uncached-declared`](features/declared-moment.md): each `external` test and `bazel run` check has a `[[gate]]` row | `scripts/test-tags.sh declared` | None |
| | [Gate tags](features/gate-tags.md): every test has one gate-level tag, and CI selects by tag | Rows `u6-gate-full.patch`, `u6-tag-filter.patch` | CI |
| The guarantee survives later contributors | [Generated build](features/generated-build.md): a hand edit is refused | Row `u1-edited-by-hand.patch` | CI |
| | Every promise above has a CI guard | The Guard column | Fails for every row marked None |

## Cost rules

- Each promise has one planted fault, the cheapest one that fails it.
- When a CI check already proves a promise, the feature file cites that check and its row in
  `build/faults/faults.tsv`. Do not drive that promise by hand.
- Each journey uses `bazel query` or `cquery` and builds nothing, except `test-size-too-big` and
  `filter-and-shard`, which run one small test. The journeys `wait-per-change` and `size-fits-ci`
  read the times of a CI log and run no test.

## When to run

- When `ci/verification-sync.sh` prints `STALE verify-build-orchestration`, drive the journeys whose
  covered files are on that line. When no covered file changed, do nothing.
- After each Full run, drive `wait-per-change` and `size-fits-ci` on the log of its test step. A
  test gets slower without any change to a covered file, so the STALE line never shows it.

## Launch

There is no server. Each journey sources `scripts/lib.sh`, which does the following:

1. Refuses a checkout with uncommitted changes to tracked files. Commit the change under test first.
2. Checks out `HEAD` in a detached worktree at `$VERIFY_ORCH_ROOT/tree`. The default root is
   `${TMPDIR:-/tmp}/verify-build-orchestration`.
3. Runs Bazel in that worktree with one output base, `$VERIFY_ORCH_ROOT/ob`.
4. Plants the fault in the worktree only, and resets the worktree with `git checkout` and `git clean`.

Set `VERIFY_ORCH_FLAGS` to add flags after each Bazel command, such as `--disk_cache=<dir>` to reuse
the action results of another output base. The journey `filter-and-shard` needs one cold build of
`//plugins/TlaPlugin:it_SpecWriterTest`.

## Doctor

Run `bash ci/verification-sync.sh`. The `verify-build-orchestration` line names the covered files
that changed since the sync commit. Then run `bazel version` in the checkout. It must print
`Build label: 8.4.2`.

## Drive

1. Map each file on the `STALE` line to its journeys with the coverage record below.
2. Read the feature file of each journey in [the feature map](features/README.md).
3. For `wait-per-change` and `size-fits-ci`, download the log of the test step:
   `gh api repos/kapp667/use4llm/actions/jobs/<job id>/logs > <log dir>/<job id>.log`.
4. Run each journey and keep its output outside `$VERIFY_ORCH_ROOT`:

	```sh
	bash .claude/skills/verify-build-orchestration/scripts/<script> <args> 2>&1 | tee <log dir>/<journey>.log
	```

A journey first checks that its planted fault fails, and prints `planted fault caught: ...`. Then it
judges the clean tree. It prints `PASS: <name>` and exits 0, prints `FAIL: <reason>` with one line
per target and exits 1, or prints `SETUP: <reason>` and exits 2. Only one journey runs on a root at
a time, and `lib.sh` takes a lock to enforce that.

## Evidence

The proof of a journey is its `planted fault caught` line, then its `PASS` line and exit 0, in the
log you kept. For a promise that a CI check proves, the proof is the CI step's success on the
commit, read with `gh api repos/kapp667/use4llm/actions/runs/<run id>/jobs`.

## Cleanup

Run `bash .claude/skills/verify-build-orchestration/scripts/cleanup.sh`. It stops the Bazel server of
`$VERIFY_ORCH_ROOT/ob`, removes the worktree, and deletes `$VERIFY_ORCH_ROOT`. The logs that you
wrote outside the root stay.

## Helpers

- `scripts/reruns.sh scope` and `scripts/reruns.sh wait <log>` run `rerun-scope` and
  `wait-per-change`. `scripts/rerun-scope.tsv` holds their probes.
- `scripts/durations.sh <log>` runs `size-fits-ci`.
- `scripts/test-tags.sh unsandboxed` and `scripts/test-tags.sh declared` run
  `unsandboxed-is-uncached` and `uncached-declared`.
- `scripts/no-lost-guarantee.sh [base]` runs `no-lost-guarantee`.
- `scripts/granularity.sh` runs `granularity-upward-edge`.
- `scripts/test-timeouts.sh` runs `test-size-too-big`. Run `scripts/test-timeouts.sh <test target>...`
  to time real tests alone. It prints each duration and each timeout warning, and exits 1 when a
  test warns or times out.
- `scripts/filter-and-shard.sh` runs `filter-and-shard`.
- `scripts/cleanup.sh` removes what the journeys created.

## Coverage record

| File | Covered part |
| --- | --- |
| `.bazelrc` | The sandbox flags of [hermetic inputs](features/hermetic-inputs.md). CI proves them |
| `build/probe` | The probe of [hermetic inputs](features/hermetic-inputs.md), and the fault of `test-size-too-big` and `size-fits-ci` |
| `ci/check-runners.sh` | The runner check of [hermetic inputs](features/hermetic-inputs.md). CI proves it |
| `build/model.toml` | The module graph of `granularity-upward-edge`, the suite sizes of `size-fits-ci` and `test-size-too-big`, the `[[gate]]` rows of `uncached-declared`, and the generated build of [generated build](features/generated-build.md) |
| `use-assembly/BUILD.bazel` | `use_home`, which decides most of `rerun-scope` |
| `use-gui/BUILD.bazel` | The package of the fault of `rerun-scope` |
| `ci/BUILD.bazel` | `//ci:role_split_test`, which the faults of `unsandboxed-is-uncached`, `uncached-declared` and `no-lost-guarantee` change |
| `.claude/BUILD.bazel` | The skill files that the skill probes of `rerun-scope` reach |
| `build/rules/junit.bzl` | The size, the `_bin` target and the runner arguments of `junit5_test`: `size-fits-ci`, `no-lost-guarantee`, `test-size-too-big`, `filter-and-shard` |
| `build/junit/Runner.java` | `filter-and-shard` |
| `ci/gate_levels.py` | [Gate tags](features/gate-tags.md). CI proves it |
| `ci/noop-build.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `ci/reproducible.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `tools/buildgen/buildgen.py` | [Generated build](features/generated-build.md). CI proves it |
| `build/faults/faults.tsv` | The rows that the CI-proved features cite, and the rows that `no-lost-guarantee` keeps |
| `.github/workflows/pr.yml` | The CI steps that the CI-proved features cite, and the `bazel run` steps of `uncached-declared` |
| `.github/workflows/full.yml` | The planted-fault step, the uncached test step, and the `bazel run` steps of `uncached-declared` |

Sync commit: `65f39988`. Every other `BUILD.bazel` and `.bzl` file of the tree also decides
`rerun-scope`, `no-lost-guarantee` and `unsandboxed-is-uncached`, and is not listed. At
`65f39988`, the journeys gave these verdicts. The Full log is job 152857725404, and the PR log is
job 152788107929.

- `rerun-scope` FAIL. A TLA+ plugin change reruns `it_OracleIT`, `it_ModelValidatorChecksIT`,
  `unit_BoundsTest`, `it_UseSkillChecksIT`, `unit_ScriptTest`, `tla_ci_test`, `it_ShellIT` and
  `//ci:check_inputs_test`. A ModelValidator change reruns 47 TlaPlugin tests through
  `use_home`. A change to one skill reruns `it_ModelValidatorChecksIT`, `//ci:run_records_test`,
  `//ci:check_inputs_test` and the checks of the other skill family.
- `wait-per-change` FAIL on the Full log. A one-file change waits for `it_OracleIT` (1362.7 s),
  `it_TlaPluginSkillsIT` (862.5 s), `tla_ci_test` (799.0 s), `it_UseSkillChecksIT` (715.8 s) and
  `it_ModelValidatorChecksIT` (485.5 s).
- `size-fits-ci` FAIL. On the PR log, `it_ClaimHarnessTest` timed out at 300.2 s. Below the lower bound
  of their timeout, 118 tests ran on the Full log and 104 on the PR log, such as the `use-core` unit tests sized
  `medium` that run in 1 s to 13 s.
- `unsandboxed-is-uncached` PASS.
- `uncached-declared` FAIL. The 13 tests tagged `external` and the 9 targets that the workflows
  start with `bazel run`, such as `//build/faults:all`, have no `[[gate]]` row.
- `no-lost-guarantee` PASS from `bcdff459`.
- `granularity-upward-edge` PASS.
