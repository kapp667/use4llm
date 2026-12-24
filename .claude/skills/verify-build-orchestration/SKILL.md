---
name: verify-build-orchestration
description: Check that this repository's Bazel build gives a true verdict at the cost of the change, against the official Bazel 8.4.2 documentation. A change reruns only the tests that read it, down to one test class or one skill, and its verdict waits for no test longer than 300 s. Each test's timeout fits its CI time. A test outside the sandbox is never cached, and an undeclared input fails in the sandbox. A check that ignores the diff has a declared moment and reason. No test or planted fault of the base is lost. --test_filter and shard_count reach the JUnit runner. Every test has one gate-level tag. A rerun does no work, and a cached result equals a clean run. The build definition is generated. Run on demand only, never as a pull-request gate.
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
| A change reruns only what depends on it | [`rerun-scope`](features/granularity.md#rerun-scope): each class of one-line change in `ci/rerun-scope.tsv` reruns only the tests that its row allows | Row `u6-rerun-scope.patch` and the `pr.yml` step that runs `ci/rerun-scope.sh` | CI |
| | [`granularity-upward-edge`](features/granularity.md#granularity-upward-edge): a plugin change reaches no `//use-core` target | `scripts/granularity.sh` | None |
| A green tells the truth | [`undeclared-read`](features/hermetic-inputs.md): an undeclared input fails in the sandbox | Row `u1-probe-declared-file.patch` | CI |
| | [`unsandboxed-is-uncached`](features/hermetic-inputs.md#unsandboxed-is-uncached): a test outside the sandbox carries `external` | `scripts/test-tags.sh unsandboxed` | None |
| | [Cache correctness](features/cache-correctness.md): a rerun does no work, and a cached result equals a clean run | Rows `u6-second-build.patch`, `u4-timestamp.patch` | CI |
| | [`filter-and-shard`](features/filter-and-shard.md): `--test_filter` and `shard_count` reach the runner | `scripts/filter-and-shard.sh` | None |
| The wait follows the size of the change | [`wait-per-change`](features/granularity.md#wait-per-change): no test that a row of `ci/rerun-scope.tsv` reaches ran longer than 300 s | `scripts/reruns.sh wait <log>` | None |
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

- Run the skill on demand only. No schedule runs it, and it never gates a pull request. Work lands
  in many small pull requests, and a per-PR run would slow each of them. This was decided on
  2026-12-15.
- Drive `wait-per-change` and `size-fits-ci` on the log of the latest Full run. A test gets slower
  without any change to a build file, so only a CI log shows it.
- When `ci/verification-sync.sh` prints `STALE verify-build-orchestration`, run the skill, and move
  the sync commit once its journeys pass.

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

- `scripts/reruns.sh wait <log>` runs `wait-per-change` on the rows of `ci/rerun-scope.tsv`.
- `scripts/attempts.py <attempts-*.json>...` prints one line per test attempt of a CI run: the run, the runner, the
  label, the attempt, the status and the duration. CI keeps the files as the artifact `test-attempts` of each run.
  Compare a timed-out test with the other tests of the same run to tell a slow runner from an unstable test.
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
| `use-assembly/BUILD.bazel` | The USE homes and their visibility, which decide most of `rerun-scope` and the planted reader of `granularity-upward-edge` |
| `prototypes/use-to-tla/BUILD.bazel` | The prototype tests, their steps, sizes and data: `granularity-upward-edge`, `size-fits-ci`, `wait-per-change`. `//tools/buildgen:u5b_tree_test` proves in CI that each step of `tla-ci.sh` runs in exactly one test |
| `build/faults/planted-fault.sh` | The rows that a push keeps (`--changes`). CI proves it |
| `build/rules/junit.bzl` | The size, the `_bin` target and the runner arguments of `junit5_test`: `size-fits-ci`, `no-lost-guarantee`, `test-size-too-big`, `filter-and-shard` |
| `build/junit/Runner.java` | `filter-and-shard` |
| `ci/gate_levels.py` | [Gate tags](features/gate-tags.md). CI proves it |
| `ci/noop-build.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `ci/reproducible.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `tools/buildgen/buildgen.py` | [Generated build](features/generated-build.md). CI proves it |
| `build/faults/faults.tsv` | The rows that the CI-proved features cite, and the rows that `no-lost-guarantee` keeps |
| `.github/workflows/pr.yml` | The CI steps that the CI-proved features cite, and the `bazel run` steps of `uncached-declared` |
| `.github/workflows/full.yml` | The planted-fault step, the uncached test step, and the `bazel run` steps of `uncached-declared` |
| `ci/rerun-scope.sh` | [`rerun-scope`](features/granularity.md#rerun-scope). CI proves it |
| `ci/rerun-scope.tsv` | The rows of `rerun-scope` and `wait-per-change` |

Sync commit: `be02d5aa`. It sizes `tla_ci_await_g1_test` `large`, because it timed out at 300.2 s in a CI run, and `tla_ci_probe_u3b_test` `large`, because it took 244.1 s in that run (#371). `granularity-upward-edge` and `no-lost-guarantee` do not read a size.

Before it, the sync commit was `179eaebd`. It merges `TLA+` at `aff56daa` into the branch that sizes `verify-tla-plugin-labels` `large`, because it timed out at 300.2 s in a CI run, and `UnboundVariableTest` `large`, because it took 235.2 s (#371). `granularity-upward-edge` and `no-lost-guarantee` do not read a size.

On the `TLA+` side of the merge, the sync commit was `ca5aab37`. It merges the plugin branch at `b0fb53d7`, which sizes `TlaCommandThrowableTest` `medium`, into the branch that adds `verify-annotations`. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `b0fb53d7` pass, and so does `ci/rerun-scope.sh`. No journey's steps changed.

On the branch side of the merge, the sync commit was `6e4d0fb9`. It merges the branch that fixes the false passes of the TLA+ plugin, at `12958a4d`, into the branch that adds `verify-annotations`, and neither side's sync commit covers both changes. In `build/model.toml`, the USE skill checks also read `.claude/skills/verify-annotations/**`. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached`, `test-size-too-big` and `no-lost-guarantee` with the base `12958a4d` pass, and so does `ci/rerun-scope.sh`. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree. No journey's steps changed.

On the other side of the merge, the sync commit was `59adca42`. It sizes `TlaCommandThrowableTest` `medium`, because it took 56.8 s of its 60 s in a CI run (#371). `granularity-upward-edge` and `no-lost-guarantee` do not read a size.

Before both, the sync commit was `902730b8`. It merges `TLA+` at `1d16943c` into the branch that fixes the false passes of the TLA+ plugin, and neither side's sync commit covers both changes. `build/model.toml` also sizes four new test classes `medium`: `AssignedParameterTest`, `RuntimeTypeTest`, `ReservedWordTest` and `RefusedInitTest`. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `1d16943c` pass, and so does `ci/rerun-scope.sh`. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree. No journey's steps changed.

On the branch side of the merge, the sync commit was `61330608`. Since `f4219dc0`, `build/model.toml` sizes six new test classes of the TLA+ plugin `medium` and two skill targets, `verify-tla-plugin-names` and `verify-tla-plugin-undefined`, `large`, and `buildgen` regenerated the two BUILD files with them. `granularity-upward-edge` passes, and so does `bazel run //tools/buildgen -- check`. Run uncached and one at a time with `--test_verbose_timeout_warnings`, the classes `CollectionKindTest`, `GeneratedNamesTest`, `PreconditionTest`, `UndefinedValueTest`, `UnreadValueTest` and `ValueSyntaxTest` took 5 s to 18 s, the names check 138 s and the undefined check 161 s, and none timed out. Bazel warns that the six classes fit `small` and the names check `medium`: this finding of `test-size-too-big` is open, because the sizes leave room for CI, where four tests run at a time. No CI run holds these targets yet, so `wait-per-change` and `size-fits-ci` were not run. No journey's steps changed.

On the `TLA+` side of the merge, the sync commit was `eed4a954`. It merges `TLA+` at `c3e32a36` into the branch that splits the prototype CI, and neither side's sync commit covers both changes. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `c3e32a36` pass, and so does `ci/rerun-scope.sh`. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree. No journey's steps changed.

On the branch side of the merge, the sync commit was `e0bc4ddb`. `prototypes/use-to-tla/BUILD.bazel` splits `//prototypes/use-to-tla:tla_ci_test`, which took 3288.5 s and 3106.6 s on two PR jobs, into eleven tests and a rest. `build/faults/faults.tsv` gains the row `u5-tla-ci-new-step.patch`: a failing step added to `tla-ci.sh` that no test lists. That row passes. The patch of the row `u5-tla-ci-sh.patch` has new context lines. The row passes only on a machine with no host `python3`, such as the CI container. No journey's steps changed. `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `4d714d42` pass, and so does `ci/rerun-scope.sh`. `uncached-declared` fails with the same list as before. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree.

On the `TLA+` side of the merge, the sync commit was `7881656d`. `build/model.toml` sizes `NestedExprClaimsTest` large. It took 298.9 s on one Full run and reached the 300 s timeout of a medium test on another. On the logs of these two runs, `scripts/durations.sh` no longer names it. It still names tests above 80% of their timeout: `//prototypes/use-to-tla:tla_ci_test` on both runs, with 3288.5 s and 3106.6 s of 3600 s, and on one run `target_scenarios_test`, `it_TlaCommandThrowableTest` and the `verify-tla-plugin-labels` check. It also names tests that fit a smaller timeout. `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `4d714d42` pass, and so does `ci/rerun-scope.sh`. No journey's steps changed.

Before it, the sync commit was `b63b2ae0`. It merges `TLA+` at `4d714d42` into the branch that adds `verify-imports`, and neither side's sync commit covers both changes. In `build/model.toml`, the USE skill checks also read `.claude/skills/verify-imports/**`. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `4d714d42` pass, and so does `ci/rerun-scope.sh`. `uncached-declared` failed before the merge with the same list as at `e5b819ce`. `size-fits-ci` did not run, because it needs a CI log of this tree. No journey's steps changed.

Before it, the sync commit was `784cc152`. It merges `TLA+` at `67d9f1cf` into the branch that adds three USE skill checks, and neither side's sync commit covers both changes. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `67d9f1cf` pass, and so does `ci/rerun-scope.sh`. `uncached-declared` fails with the same list as before. No journey's steps changed.

On the branch side of the merge, the sync commit was `db1d9d83`. In `build/model.toml`, the USE skill checks read three more folders, `verify-failed-call`, `verify-shell-pause` and `verify-printed-expression`. No journey's steps changed. `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `da81c3a6` pass, and so does `ci/rerun-scope.sh`. `uncached-declared` fails with the same list as before. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree.

On the `TLA+` side of the merge, the sync commit was `2de3323b`. `build/model.toml` sizes `EnabledClaimsTest`, `ProcedureRefusalsTest` and the new `VerdictGeneratedAndUsageTest` medium (#324). The first two each reached the 60 s timeout of a small test on a Full run. The third takes 16 of the 33 tests of `VerdictFileTest`, which once reached 300 s. Run together without a cache, the two halves took 51.1 s and 47.5 s. No journey's steps changed. `no-lost-guarantee`, `granularity-upward-edge`, `unsandboxed-is-uncached` and `ci/rerun-scope.sh` pass. `size-fits-ci` did not run, because it needs a CI log of this tree.

Before it, the sync commit was `e5b819ce`. It merges `TLA+` at `78564572` into the branch that adds `guide_test`, and neither side's sync commit covers both changes. On the merged tree, `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` with the base `f4219dc0` pass, and so do `ci/rerun-scope.sh` and `fault_rows_test`. `uncached-declared` fails as before, and its list has two more `bazel run` targets, `//tools/model_status` and `//tools/model_status:publish`, which `model-status.yml` runs. No journey's steps changed.

On the `TLA+` side of the merge, the sync commit was `618cd719`. The row of `u8-archived-url.patch` in `build/faults/faults.tsv` accepts any line number. `//tools/buildgen:fault_rows_test` replays the rows of `buildgen check` and of `workflow_shape_test` on each pull request. No journey's steps changed, and `lib.sh` and `reruns.sh` now start the Bazel server without the lock, so journeys run back to back. `no-lost-guarantee`, `unsandboxed-is-uncached` and `uncached-declared` ran in a row on one root. The first two pass. `uncached-declared` fails as before, and its list has one more test, `fault_rows_test`, which is tagged `external` and has no `[[gate]]` row.

On the branch side of the merge, the sync commit was `c51e6037`. A new package, `//plugins/docs/tla-plugin-in-ci`, holds `guide_test`, which runs the released plugin. `ci/rerun-scope.tsv` allows it in the emitter row and the ModelValidator row, `tools/buildgen/buildgen.py` lists its hand-written `BUILD.bazel` in `CLOSED_FIXED`, and `build/model.toml` splits the `plugins/docs/**` row in two so that the package is covered. `granularity-upward-edge` failed on `guide_test`, and `scripts/granularity.sh` now lists it as a reader. `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` pass, and so does `ci/rerun-scope.sh`. `uncached-declared` fails with the same list as at `f281edcd`. `guide_test` ran 32.0 s alone, with no timeout warning at `medium`. `size-fits-ci` and `wait-per-change` did not run: they need a CI log of this tree. No other journey's steps changed.

Before it, the sync commit was `f4219dc0`. `use-assembly/BUILD.bazel` adds `//docs:__pkg__` to the visibility of `use_home_tla`, and `ci/rerun-scope.tsv` gains a row for a target model and allows `//docs:target_table_test` in its emitter row. That test runs `tla -check` on the target models, so it reads the plugin jar. `granularity-upward-edge` failed on it, and `scripts/granularity.sh` now lists it as a reader. `granularity-upward-edge`, `unsandboxed-is-uncached` and `no-lost-guarantee` pass, and so does `ci/rerun-scope.sh`. On the PR job 158505233365, `wait-per-change` fails for five tests that are older than this change. `size-fits-ci` fails for `//docs:target_scenarios_test` (24.1 s), which is `small` now, for `//docs:target_table_test` (13.0 s), and for tests that are older than this change. `target_table_test` stays `medium`, because `targets.py` gives each run 240 s and reports a longer one as `timeout`.

Before it, the sync commit was `0df0a508`. `build/model.toml` gives two new test classes of the TLA+ plugin the size `medium`: `UnboundVariableTest` (#305) and `NestedExprClaimsTest` (#299). `scripts/test-timeouts.sh` over both targets prints `every test fits its timeout` (89.2 s and 71.7 s). No journey's steps changed. Before it, the sync commit was `7ee001c4`. It merges `TLA+` at `7a2c7b0c` into the U18a branch. From that side, `7302057d`: `tools/model_status/BUILD.bazel` is hand-written, so `tools/buildgen/buildgen.py` lists it in `CLOSED_FIXED`, and `use-assembly/BUILD.bazel` adds `//tools/model_status:__pkg__` to the visibility of `use_home`. The new reader is the `py_binary` `//tools/model_status`, not a test, so no test target gains `use_home` as an input and `rerun-scope` is unchanged. `scripts/granularity.sh` passes (`PASS: granularity-upward-edge`). `bazel run //tools/buildgen -- check` passes. No journey's steps changed. The previous sync commit was `3e2f21f0`. From the U18a side, `a2db247b`: `StepsShellTest` has been medium in the `sizes` of the TlaPlugin `it` suite in `build/model.toml` since `4c2da5cd`, and `bazel run //tools/buildgen` regenerates its size line in `plugins/TlaPlugin/BUILD.bazel` with it. `scripts/test-timeouts.sh //plugins/TlaPlugin:it_TlaCommandTest //plugins/TlaPlugin:it_StepsShellTest` exits 1 on `a2db247b`. Alone, `it_StepsShellTest` ran 18.6 s and `it_TlaCommandTest` 94.8 s, and each gets the warning `outside of range`, the finding `test-size-too-big` that stays open for `TlaCommandTest` below. The sizes come from the runs in CI, where four tests run at a time. No journey's steps changed. Earlier sync: `3e2f21f0`. `TlaCommandTest` moves from medium to large in the `sizes` of the TlaPlugin `it` suite in `build/model.toml`. `bazel run //tools/buildgen` regenerates the size line of `it_TlaCommandTest` in `plugins/TlaPlugin/BUILD.bazel` with it. In CI, where four tests run at a time, it timed out at 300.5 s under medium. Alone it ran 89.1 s under medium and 85.3 s under large. `scripts/test-timeouts.sh //plugins/TlaPlugin:it_TlaCommandTest` exits 1 at large, with the warning `outside of range for LONG tests`, because the test runs below the 300 s lower bound of a long test. This finding of `test-size-too-big` is open. No size fits both the 300 s CI run and the 85 s run alone, and a faster test removes the warning. `bazel run //tools/buildgen -- check` passes. No journey's steps changed. The previous sync commit was `512606c3`. Earlier sync: `build/model.toml` gains one row, `verify-tla-plugin-slice` large in the `sizes` of the skill targets, and `bazel run //tools/buildgen` regenerates `plugins/TlaPlugin/checks/BUILD.bazel` with it. The slice check timed out at 300 s of a medium test in CI after it ran 271 s on a local run, and `scripts/test-timeouts.sh` on the target passes alone in 94.9 s with a warm cache. A large test times out at 900 s. `bazel run //tools/buildgen -- check` passes. No journey's steps changed. The previous sync commit was `47045141`. Earlier sync: It adds a second restore key to the cache restore step of `pr.yml`, `full.yml` and `upstream-intake.yml`. No feature cites that step: `second-build` cites the `ci/noop-build.sh` step, `timestamp` and the planted-fault rows cite `full.yml` steps that did not change, and the scheduled run of `full.yml` runs the tests with `--disk_cache=` empty. Bazel 8.4.2 serves a disk cache entry only for the same action digest, so the restore cannot change what a rerun or a cached result is. No journey's steps changed. The previous sync commit was `70e72904`. Earlier sync: at `70e72904`, `build/model.toml` gains one row, `verify-tla-plugin-pipeline` large in the `sizes` of the skill targets, and `bazel run //tools/buildgen` regenerates `plugins/TlaPlugin/checks/BUILD.bazel` with it. The check ran under 300 s of a medium test when a second check ran beside it (it timed out once), and `scripts/test-timeouts.sh` on the pipeline and expr targets reports `every test fits its timeout`: the pipeline target ran 311 s with the steps check running beside it, above the 240 s margin of a medium test. `bazel run //tools/buildgen -- check` passes. No journey's steps changed. Earlier sync: Since `947bd633`, `build/model.toml` changed in three places. The TLA+ plugin joins NullAway (`com.uber.nullaway:nullaway:0.13.8`, error level, on `org.tzi.use.tla.read.slice` only) in its Error Prone flags and its `m2_tla` artifacts. The skill target `verify-tla-plugin-slice` reads `.claude/skills/verify-tla-plugin/**` and `docs/proof-chain/metrics/**`. The generator adds the target `it_TlaPluginSkillsIT_verify-tla-plugin-slice`. `scripts/granularity.sh` passes (`PASS: granularity-upward-edge`). `scripts/test-timeouts.sh` passes for the new target (91.6 s, default size medium) and for the pipeline target (103.0 s, medium). It timed out the pipeline target at 300 s and ran the process target in 291 s when a 21-minute check ran on the same 4 cores, so each timing was measured alone. `scripts/test-tags.sh declared` prints `FAIL` for `//build/probe:undeclared_read_test` and five `//tools/buildgen:u*_tree_test` targets, which carry the tag `external` and have no `[[gate]]` row. None of them is touched by the slice work, and `model.toml` gained no `[[gate]]` row, so this is a gap of the base and not drift of the skill. It is a finding for the owner of the gate rows. Before it, the sync commit was `947bd633`. Its earlier note follows. It sizes `VerdictFileTest` medium in `build/model.toml`: a parallel CI run passed the
60 s timeout of a small test. `scripts/test-timeouts.sh //plugins/TlaPlugin:it_VerdictFileTest` then passed it in 35.5 s
alone with no warning. Before it, `8f2408c6` added `GeneratedActions` to the TLA+ plugin pattern of the handover row of
`ci/rerun-scope.tsv`: the test reads handover models through `tla.handover`, as its siblings do. `ci/rerun-scope.sh --config=ci`
failed on that test before the change and passed after it. No journey's steps changed. The previous sync commit was `f281edcd`. Every other `BUILD.bazel` and `.bzl` file of the tree also decides
`rerun-scope`, `no-lost-guarantee` and `unsandboxed-is-uncached`, and is not listed.

At `f281edcd`, `build/model.toml` changed by two entries since `97e54ce8`: the class `GeneratedActionsTest` joins the TLA+
plugin's `class_sysprops` (it gets the `tla.handover` path, like its siblings), and the USE skill checks read
`.claude/skills/verify-exit-status/**`. No journey's steps changed. The three journeys that need no CI log ran on the
committed tree: `granularity-upward-edge` PASS, `unsandboxed-is-uncached` PASS, and `uncached-declared` FAIL with the same
list as before, 13 tests tagged `external` and 9 `bazel run` targets with no `[[gate]]` row. `size-fits-ci` and
`wait-per-change` did not run: they need a CI log of this tree.

At `97e54ce8`, `build/model.toml` sizes `//plugins/ModelValidator:unit_TestSuite` large again. On the PR job of
`f0a2ae42`, 153363679794, the suite timed out at the 300 s limit of the medium size that `350c6c52` gave it, and an
earlier CI run took 395.3 s (`plugins/docs/bazel-migration/run/evidence/u3-ci.txt`). That is the first misfit of
`size-fits-ci` in a CI run after the resize: a 20 % margin over a few logs misses this suite's spread. No journey's
steps changed, so no journey was rerun.

At `fcc25f9e`, the journeys gave these verdicts. The logs are the PR and Full jobs of `e6766261`, 153105625324 and
153105588518, read together.

- `rerun-scope` is a CI check now. `ci/rerun-scope.sh` passed, and row `u6-rerun-scope.patch` passed.
- `size-fits-ci` PASS after the sizes of `350c6c52`. The same logs gave 125 misfits before them. The sizes come from
  these logs, so the next CI runs are the real test.
- `wait-per-change` FAIL, as before: `it_OracleIT` (835.6 s), `it_UseSkillChecksIT` (800.0 s),
  `it_ModelValidatorChecksIT` (379.5 s), `verify-tla-plugin-process` (304.5 s) and `it_CollectionClaimsTest` (300.3 s).
- `no-lost-guarantee`, `granularity-upward-edge` and `unsandboxed-is-uncached` PASS.

At `a51546fb`, the journeys that need no CI log gave these verdicts. `wait-per-change` and
`size-fits-ci` did not run: the Full run of `c45590ba` had not finished, and no other Full run of
this tree exists.

- `rerun-scope` FAIL. A TLA+ plugin source, a ModelValidator source and a USE skill each rerun
  `//ci:check_inputs_test`. A change to one skill of either family also reruns
  `//ci:run_records_test`. The ModelValidator row and the new handover row reach no other
  unlisted test.
- `granularity-upward-edge` PASS.
- `no-lost-guarantee` PASS.
- `unsandboxed-is-uncached` PASS.
- `uncached-declared` FAIL, with the same list as at `878909db`. The 13 tests tagged `external`,
  such as `//build/probe:undeclared_read_test` and the 12 `*_tree_test` targets of
  `//tools/buildgen`, and the 9 `bazel run` targets have no `[[gate]]` row.

The same commits narrow two inputs. The suite key `each.sysprops` gives `use_home`, the home with
the ModelValidator, to `it_TlaPluginSkillsIT_verify-tla-plugin-model` alone. The other skill
targets read `use_home_tla`. The sysprop `tla.handover` goes, through `class_sysprops`, to the 29
TlaPlugin test classes that call `Env.handover`, `Env.model`, `Gen.handover` or `Steps.readFile`,
directly or through a helper class. A class that reads the folder without the sysprop fails in
`Env.require`. Of the skill targets, only `verify-tla-plugin` and `verify-tla-plugin-pipeline` read
the folder. `bazel query 'tests(rdeps(//..., set(<file>)) except kind(test_suite, //...))'` named 7
tests in place of 14 for `UseKodkodModelValidator.java`, and 33 in place of 58 for
`p2p/tla-plugin/handover/claims-a.tsv`. The 27 tests that lost an input passed on the new inputs.
The ModelValidator probe of `scripts/rerun-scope.tsv` now matches only jars of the main repository.
It used to match the jar of the pinned USE 7.5.0 release, so the journey reported `tla_ci_test`
and `tla_ci_plan_test` as reruns of a ModelValidator change.

At `878909db`, before these commits, the journey `rerun-scope` reported a ModelValidator change as
rerunning the 8 skill targets. At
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

At `878909db`, after the merge of the refactor branch, the journeys that need no CI log gave these
verdicts. `wait-per-change` and `size-fits-ci` need the log of a Full run of this tree, which does
not exist yet.

- `rerun-scope` FAIL, with 16 rows in place of the 8 tests, 47 tests and 4 tests above. A TLA+
  plugin change reruns `//ci:check_inputs_test` only. A ModelValidator change reruns
  `//ci:check_inputs_test`, the 8 `it_TlaPluginSkillsIT_*` targets, `tla_ci_plan_test` and
  `tla_ci_test`. A change to one skill reruns `//ci:check_inputs_test` and `//ci:run_records_test`.
- `granularity-upward-edge` PASS. The planted reader of `use_home` in `use-gui` fails with `is not visible`.
- `no-lost-guarantee` PASS against `65f39988`.
- `unsandboxed-is-uncached` PASS.
- `uncached-declared` FAIL. 6 tests tagged `external` and the same 9 `bazel run` targets have no
  `[[gate]]` row.

The same commit gives the sysprop `tla.plan` to `CoverageTest` alone, under the suite key
`class_sysprops`. `bazel query 'tests(rdeps(//..., set(p2p/tla-plugin/plan.md)) except kind(test_suite, //...))'`
named 46 tests before it and 2 after it: `it_CoverageTest` and `//ci:run_records_test`. It splits
the claim run of `ClaimHarnessTest`, which timed out at 300 s on the pull-request runs of #257 to
#259, into `ClaimRunPart0Test` to `ClaimRunPart2Test`. In a parallel run of
`//plugins/TlaPlugin:all` they passed in 61.5 s, 49.9 s and 54.0 s.

Earlier notes of the refactor branch: Since `db2d494d`, each test class compiles in a library of its own, the TLA+ plugin tests read `src/main/**` and `src/test/resources/**` in place of `src/**`, and each TLA+ plugin skill runs as a target of its own. `scripts/granularity.sh` checks that a change to `ExprClaimsTest.java` reruns that test only, and that a change to one skill reruns that skill and the `//ci` checks. `bazel test //use-core/... //use-gui/... //plugins/TlaPlugin/...` passed 118 tests. After a one-line change to `ExprClaimsTest.java` and to `verify-tla-plugin-expr/expr_check.py`, the same command executed 2 of 118 tests. The skill targets keep the `enormous` size of the suite. Alone in a parallel run, the longest took 197.5 s. Earlier note: Since `bcdff459`, each test names the USE home that holds the plugins it reads (`use_home_core`, `use_home_mv`, `use_home_tla`, or `use_home` for both), each skill check names its skill folders, and the prototype CI is two tests split by the inputs of their steps. `scripts/granularity.sh` passed on the new graph. It lists the tests outside `//plugins/TlaPlugin` that read the plugin, and a planted reader of `use_home` in `//use-gui` fails at analysis with `is not visible`. `tla_ci_plan_test` is medium: `bazel test --test_verbose_timeout_warnings //prototypes/use-to-tla:tla_ci_plan_test` passed it in 95.2 s, above the 60 s of `small`. The push run of `//build/faults:all` keeps only the rows that the push can move, and the nightly run keeps every row. The other promises did not change. Earlier note: Since `37a595d3`, U12 added `CollectionClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_CollectionClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 78.5 s alone with no warning. That is above the 60 s timeout of `small`, so the size stays medium. Earlier note: Since `1bab316d`, U11 added `ExprClaimsTest` and `ExprRefusalsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_ExprClaimsTest //plugins/TlaPlugin:it_ExprRefusalsTest`, the command of `scripts/test-timeouts.sh <target>`, passed them in 31.0 s and 4.7 s alone. `ExprClaimsTest` took 118.2 s in the uncached parallel run of `//plugins/TlaPlugin/...`, above the 60 s timeout of `small`, so it stays medium. Bazel warns that `ExprRefusalsTest` fits `small`, and it took 8.1 s in the parallel run. This finding of `test-size-too-big` is open. Since `9ca4ca7a`, U10 added `EnabledClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_EnabledClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 11.5 s alone and warned that it fits `small`. In the uncached parallel run of `//plugins/TlaPlugin/...` it took 22.2 s, about a third of the 60 s timeout of `small`, as `LivenessShellTest` (27.6 s) does, so the size stays medium. No other promise of this skill changed. Earlier note: Since `fa774140`, U9 added `RefinesClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_RefinesClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 15.7 s alone and warned that it fits `small`. In the uncached parallel run of `//plugins/TlaPlugin/...` it took 47.8 s, close to the 60 s timeout of `small`, so the size stays medium, as for `ChoiceClaimsTest` at `8882160a`. No other promise of this skill changed.
Since `8882160a`, U8 added `ProcedureClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_ProcedureClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 30.1 s alone with no timeout warning, so the size holds. No other promise of this skill changed.
At `8882160a`, the commit sized `ChoiceClaimsTest` medium again: alone it runs in about 18 s, but a full parallel run of the plugin tests passed its 60 s small timeout. It merges the U6 branch, whose cache-shrink step now stops the Bazel server by SIGKILL, outside the covered parts. Since `de43b807`, which merged U6 and the cache-shrink fix, U7 added `ChoiceClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `scripts/test-timeouts.sh //plugins/TlaPlugin:it_ChoiceClaimsTest` passed it in 18.1 s alone and warned that it fits `small`. `bd523a06` drops the entry and regenerates `plugins/TlaPlugin/BUILD.bazel`. The same script then passes the test in 17.2 s with no warning. No other promise of this skill changed.
At `de43b807`, `scripts/test-timeouts.sh //plugins/TlaPlugin:it_ProcessClaimsTest` passed the test in 26.0 s and in 27.1 s alone. It warns that both are below the 30 s bound of a moderate test. This finding of `test-size-too-big` is open: the test fits `small`.
At `32691cde`, the three journeys passed on the commit that follows it, which changes only this skill. The fixes of issue #210 and of the TlaPlugin test sizes landed in the commits up to it.
