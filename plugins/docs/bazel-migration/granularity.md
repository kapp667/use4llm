# Build granularity: a diff reruns only what it touches

Goal: a Bazel build where every check declares exactly what it reads, so a green never lies and a diff reruns only
what it touches. Labels: measured (run for this report), read (a file or log line), inferred.

## 1. The problem

A test reruns when one of its declared inputs changes. Three catch-all inputs made most tests read far more than
they use, so a change to the TLA+ plugin reran the ModelValidator oracle, the USE shell tests, the USE skill checks
and the prototype CI. On the U11 merge (run 49587302113, Full job), 60 of 171 tests ran for 8001.6 s of test time,
and the planted faults ran 42 rows for 3591 s (read). About 68 % of that test time had no link to the diff (read).
The agent waits for this verdict on every pull request, so its wait grew with the repository, not with its change.

## 2. How the graph is produced and why it had this shape

- `//tools/buildgen` writes every generated `BUILD.bazel` from `build/model.toml`. A suite's data is the module's
  `inputs` plus the runfiles paths that its sysprops name (`module_data`, `test_value`, `RUNFILES_LABELS` in
  `tools/buildgen/buildgen.py`). A model key `use_home = true` added `//use-assembly:use_home` to every suite of the
  module, also to suites that name no home (read).
- `//use-assembly:use_home` held both plugins built here. Shape section 4.4 made it "the only owner of that layout"
  for the release zip (read, `plugins/docs/bazel-migration/shape.md`). Every IT then took it, whatever it tested.
- `//.claude:skills` was `glob(["skills/**"])`. Commit 7c342537 named "the shipped skills as inputs" of the TLA+
  checks and use-skill-checks through one hand-written package (read). Each check got all 29 skill folders.
- `//prototypes/use-to-tla:tla_ci_test` ran all 30 steps of `ci/tla-ci.sh` in one test with `glob(["**"])` as data
  (commits 00b9bde2 and 50c9170f, read). The plan steps read `p2p/tla-plugin/decisions.tsv`, `units/` and
  `plugins/README.md`, which every plugin unit changes, so the 21-minute prototype CI reran on each unit.
- `//build/faults:all` is a `bazel run` script outside the graph (shape table, "visible faults only; run by
  `full.yml`", read). It ran every row on every push.

## 3. Changes, each with the observation that led to it

| Change | Observation |
| --- | --- |
| Four USE homes: `use_home` (both plugins: release zip, `//ci:check_inputs_test`, the TLA+ skills), `use_home_core`, `use_home_mv`, `use_home_tla`. Each test names the home it reads in a sysprop, and the model key `use_home` is gone | `it_ShellIT` passed on `use_home_core` in 74.9 s (measured). The TLA+ plugin sources name no ModelValidator class (read, grep) |
| The steps chunks read `use_home_tla` | A chunk on `use_home_core` failed its `UseChunk` action: `steps_check.py use` runs the plugin (measured) |
| One filegroup per skill folder, `//.claude:skills_<folder>`. A model input `.claude/skills/<pattern>*/**` expands to one filegroup per matching folder. The whole-folder filegroup is visible to `//ci` only | `UseSkillChecksIT` reads 9 skills, `ModelValidatorChecksIT` one, `TlaPluginSkillsIT` the `verify-tla-plugin*` folders (read, the IT sources) |
| `tla_ci_test` splits into `tla_ci_plan_test` (6 plan steps, medium) and `tla_ci_test` (the other steps, on `analysis/`, `ops-probe/`, `translator/` and `use_home_core`). `tla-ci.sh` takes `TLA_CI_ONLY` and `TLA_CI_SKIP` | The prototype steps read no unit folder and no top-level file (read, grep). The plan test passed in 95.2 s (measured) |
| `planted-fault.sh --changes <range>` keeps the rows whose result the range can move. The Full push run passes the push range. The nightly run and a dispatch run every row | 13 of 42 rows read nothing that U11 changed (measured, `--list`) |
| Rows `u3-use-home-plugin-jar` and `u5-tla-ci-sh` follow the new targets | The `u5` row ran the whole prototype CI, 1133 s, to see its first step fail (read) |

## 4. The six needs

| Need | Held | Before | After |
| --- | --- | --- | --- |
| A change reruns only the checks that depend on it | Yes | U11 diff: 74 tests, 8002 s of test time. U12 diff: the same (measured, `tests(rdeps(//..., set(<changed files>)))` at `b6d76292`) | U11 and U12 diffs: 68 tests, 2644 s. Dropped: `it_OracleIT` 2038.8 s, `tla_ci_test` 1263.5 s, `it_UseSkillChecksIT` 1222.0 s, `it_ModelValidatorChecksIT` 783.1 s, `it_ShellIT` 140.2 s, two unit tests (measured on this branch, durations read from the log) |
| A green does not lie | Yes | Every test runs in the hermetic Linux sandbox, so a narrower input set fails red, not green (read, `.bazelrc`) | Each moved test passed on its narrower inputs (section 6). A fault row that a push skips runs in the nightly run |
| The agent's wait follows the size of its change | Partly | Critical path of the U11 tests: `it_OracleIT`, 2048.5 s (read) | Longest U11 test: `it_TlaPluginSkillsIT`, 1208.7 s, which reads the plugin (inferred from the durations). One test runs all TLA+ skills, so a change to one skill still waits for all nine |
| No guarantee lost | Yes | 184 test targets, 42 fault rows | 185 test targets (one split adds one), 42 fault rows. No test is skipped, deleted or weakened. The two changed rows still fail their command with their text |
| Checks that cannot depend on the diff run at a declared moment | Yes | All fault rows on every push | Rows whose command is more than a build or test of labels (buildgen `check`, `reproducible.sh`, `noop-build.sh`, aquery and query rows) run on every push, because they read the whole tree. Every row runs nightly. The reason is in `planted-fault.sh` and `full.yml` |
| A regression is refused automatically | Yes | Nothing refused a test that read every plugin or every skill | The visibility of each plugin home names its readers, so a new reader fails at analysis (`granularity-upward-edge` plants one). `//.claude:skills` is visible to `//ci` only. A new folder that a pattern input matches makes `buildgen check` report the BUILD file stale |

## 5. Not in this pull request

- Split `it_TlaPluginSkillsIT` into one test per skill, so a change to one TLA+ skill reruns one skill (1208.7 s today).
- Fault rows that read the whole tree, such as `u4-timestamp` (504 s) and `u6-second-build` (252 s), could declare narrower inputs.
- The PR cache is capped at 3 GiB (`ci/check-cache-size.sh`). An evicted test result reruns its test on the next PR.
- `pr.yml` and `full.yml` both run the `gate-pr` tests after a merge.
- `it_ClaimHarnessTest` ran 252.1 s against its 300 s medium timeout (read).

## 6. Evidence

The before and after query outputs, the fault listings and the test logs are in the pull request comment.
