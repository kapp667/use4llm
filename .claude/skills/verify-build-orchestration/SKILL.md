---
name: verify-build-orchestration
description: Check the orchestration fundamentals of this repository's Bazel build against the official Bazel 8.4.2 documentation. An undeclared input fails in the sandbox. A change to one module or plugin reruns only the targets that read it. Each test's size and timeout fit its measured run time. --test_filter and shard_count reach the JUnit runner. Every test has exactly one gate-level tag, and the CI levels select by tag. A rerun does no work, and a cached result equals a clean run. The build definition is generated, and a hand edit is refused. Use when ci/verification-sync.sh prints STALE verify-build-orchestration, and then only for the promises whose covered files changed.
---

# Verify the build orchestration

The goal is that a green Bazel build is a true verdict. Every test runs with declared inputs, at a size and
timeout that fit its run time. The targets are fine enough that a change reruns only what it
touches. A cached result is the result that a clean run gives.

The reference is the official documentation that `.claude/skills/bazel-reference/SKILL.md`
routes to. Read that skill before you change a journey or a feature file. CI never runs this skill.

## Cost rules

- Each promise has one planted fault, the cheapest one that fails it.
- When a CI check already proves a promise, the feature file cites that check and its row in
  `build/faults/faults.tsv`. Do not drive that promise by hand.
- Run the skill only when `ci/verification-sync.sh` prints `STALE verify-build-orchestration`.
  Drive only the journeys whose covered files are on that line. There is no calendar run.
- When no covered file changed, do nothing.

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
3. Run each journey and keep its output outside `$VERIFY_ORCH_ROOT`:

	```sh
	bash .claude/skills/verify-build-orchestration/scripts/<journey>.sh 2>&1 | tee <log dir>/<journey>.log
	```

A journey prints `PASS: <name>` and exits 0, prints `FAIL: <reason>` and exits 1, or prints
`SETUP: <reason>` and exits 2. Only one journey runs on a root at a time, and `lib.sh` takes a lock
to enforce that.

## Evidence

The proof of a journey is its `PASS` line and exit 0 in the log you kept. For a promise that a CI
check proves, the proof is the CI step's success on the commit, read with
`gh api repos/kapp667/use4llm/actions/runs/<run id>/jobs`.

## Cleanup

Run `bash .claude/skills/verify-build-orchestration/scripts/cleanup.sh`. It stops the Bazel server of
`$VERIFY_ORCH_ROOT/ob`, removes the worktree, and deletes `$VERIFY_ORCH_ROOT`. The logs that you
wrote outside the root stay.

## Helpers

- `scripts/granularity.sh` runs the journey `granularity-upward-edge`.
- `scripts/test-timeouts.sh` runs the journey `test-size-too-big`. Run
  `scripts/test-timeouts.sh <test target>...` to check the size of real tests. It prints each
  duration and each timeout warning, and exits 1 when a test warns or times out.
- `scripts/filter-and-shard.sh` runs the journey `filter-and-shard`.
- `scripts/cleanup.sh` removes what the journeys created.

## Coverage record

| File | Covered part |
| --- | --- |
| `.bazelrc` | The sandbox flags of [hermetic inputs](features/hermetic-inputs.md). CI proves them |
| `build/probe` | The probe of [hermetic inputs](features/hermetic-inputs.md) and of `test-size-too-big` |
| `ci/check-runners.sh` | The runner check of [hermetic inputs](features/hermetic-inputs.md). CI proves it |
| `build/model.toml` | The module graph of `granularity-upward-edge`, the suite sizes of `test-size-too-big`, and the generated build of [generated build](features/generated-build.md) |
| `use-assembly/BUILD.bazel` | The USE homes and their visibility, which `granularity-upward-edge` checks |
| `.claude/BUILD.bazel` | The skill filegroups that the skill checks read: `granularity-upward-edge` |
| `prototypes/use-to-tla/BUILD.bazel` | The two prototype tests and their data: `granularity-upward-edge` |
| `build/faults/planted-fault.sh` | The rows that a push keeps (`--changes`). CI proves it |
| `build/rules/junit.bzl` | The size and the runner arguments of `junit5_test`: `test-size-too-big`, `filter-and-shard` |
| `build/junit/Runner.java` | `filter-and-shard` |
| `ci/gate_levels.py` | [Gate tags](features/gate-tags.md). CI proves it |
| `ci/noop-build.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `ci/reproducible.sh` | [Cache correctness](features/cache-correctness.md). CI proves it |
| `tools/buildgen/buildgen.py` | [Generated build](features/generated-build.md). CI proves it |
| `build/faults/faults.tsv` | The rows that the CI-proved features cite |
| `.github/workflows/pr.yml` | The CI steps that the CI-proved features cite |
| `.github/workflows/full.yml` | The planted-fault step and the uncached test step that the CI-proved features cite |

Sync commit: `c557dc61`. Since `db2d494d`, each test class compiles in a library of its own, the TLA+ plugin tests read `src/main/**` and `src/test/resources/**` in place of `src/**`, and each TLA+ plugin skill runs as a target of its own. `scripts/granularity.sh` checks that a change to `ExprClaimsTest.java` reruns that test only, and that a change to one skill reruns that skill and the `//ci` checks. `bazel test //use-core/... //use-gui/... //plugins/TlaPlugin/...` passed 118 tests. After a one-line change to `ExprClaimsTest.java` and to `verify-tla-plugin-expr/expr_check.py`, the same command executed 2 of 118 tests. The skill targets keep the `enormous` size of the suite. Alone in a parallel run, the longest took 197.5 s. Earlier note: Since `bcdff459`, each test names the USE home that holds the plugins it reads (`use_home_core`, `use_home_mv`, `use_home_tla`, or `use_home` for both), each skill check names its skill folders, and the prototype CI is two tests split by the inputs of their steps. `scripts/granularity.sh` passed on the new graph. It lists the tests outside `//plugins/TlaPlugin` that read the plugin, and a planted reader of `use_home` in `//use-gui` fails at analysis with `is not visible`. `tla_ci_plan_test` is medium: `bazel test --test_verbose_timeout_warnings //prototypes/use-to-tla:tla_ci_plan_test` passed it in 95.2 s, above the 60 s of `small`. The push run of `//build/faults:all` keeps only the rows that the push can move, and the nightly run keeps every row. The other promises did not change. Earlier note: Since `37a595d3`, U12 added `CollectionClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_CollectionClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 78.5 s alone with no warning. That is above the 60 s timeout of `small`, so the size stays medium. Earlier note: Since `1bab316d`, U11 added `ExprClaimsTest` and `ExprRefusalsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_ExprClaimsTest //plugins/TlaPlugin:it_ExprRefusalsTest`, the command of `scripts/test-timeouts.sh <target>`, passed them in 31.0 s and 4.7 s alone. `ExprClaimsTest` took 118.2 s in the uncached parallel run of `//plugins/TlaPlugin/...`, above the 60 s timeout of `small`, so it stays medium. Bazel warns that `ExprRefusalsTest` fits `small`, and it took 8.1 s in the parallel run. This finding of `test-size-too-big` is open. Since `9ca4ca7a`, U10 added `EnabledClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_EnabledClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 11.5 s alone and warned that it fits `small`. In the uncached parallel run of `//plugins/TlaPlugin/...` it took 22.2 s, about a third of the 60 s timeout of `small`, as `LivenessShellTest` (27.6 s) does, so the size stays medium. No other promise of this skill changed. Earlier note: Since `fa774140`, U9 added `RefinesClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_RefinesClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 15.7 s alone and warned that it fits `small`. In the uncached parallel run of `//plugins/TlaPlugin/...` it took 47.8 s, close to the 60 s timeout of `small`, so the size stays medium, as for `ChoiceClaimsTest` at `8882160a`. No other promise of this skill changed.
Since `8882160a`, U8 added `ProcedureClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `bazel test --nocache_test_results --test_verbose_timeout_warnings //plugins/TlaPlugin:it_ProcedureClaimsTest`, the command of `scripts/test-timeouts.sh <target>`, passed it in 30.1 s alone with no timeout warning, so the size holds. No other promise of this skill changed.
At `8882160a`, the commit sized `ChoiceClaimsTest` medium again: alone it runs in about 18 s, but a full parallel run of the plugin tests passed its 60 s small timeout. It merges the U6 branch, whose cache-shrink step now stops the Bazel server by SIGKILL, outside the covered parts. Since `de43b807`, which merged U6 and the cache-shrink fix, U7 added `ChoiceClaimsTest` to the `sizes` of the TlaPlugin suite in `build/model.toml` as medium. `scripts/test-timeouts.sh //plugins/TlaPlugin:it_ChoiceClaimsTest` passed it in 18.1 s alone and warned that it fits `small`. `bd523a06` drops the entry and regenerates `plugins/TlaPlugin/BUILD.bazel`. The same script then passes the test in 17.2 s with no warning. No other promise of this skill changed.
At `de43b807`, `scripts/test-timeouts.sh //plugins/TlaPlugin:it_ProcessClaimsTest` passed the test in 26.0 s and in 27.1 s alone. It warns that both are below the 30 s bound of a moderate test. This finding of `test-size-too-big` is open: the test fits `small`.
At `32691cde`, the three journeys passed on the commit that follows it, which changes only this skill. The fixes of issue #210 and of the TlaPlugin test sizes landed in the commits up to it.
