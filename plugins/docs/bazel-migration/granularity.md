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
| Each test class compiles in a `java_library` of its own (`test_libraries` in `tools/buildgen/buildgen.py`). A test-source file that names a test class depends on the library of that class. The other test sources stay in `:test_lib` | A change to one line of `ExprClaimsTest.java` reran 46 tests, 2524.8 s. Every TlaPlugin test target ran the one `:test_lib` jar that held every test class (measured, `bazel query`) |
| The TlaPlugin tests read `src/main/**` and `src/test/resources/**`, not `src/**`. Its `exports` filegroup leaves out `src/test`. `buildgen` refuses a module input that holds a test class source | The tests read `RefusalCode.java` and the generated `.tsv` files by path, and no file under `src/test/java` (read, grep). All 45 TlaPlugin tests passed on the narrower inputs (measured) |
| A suite key `each` makes one target per folder that a glob matches. `TlaPluginSkillsIT` runs the skill that the sysprop `skill` names. Each skill target reads its own folder, and `verify-tla-plugin-pipeline` also reads `verify-tla-plugin` | `it_TlaPluginSkillsIT` ran eight skills in sequence for 1208.7 s (read, Full log). `pipeline_check.py` runs `verify-tla-plugin/scripts/use-home.sh` (read) |
| Row `u5-reruns` follows the `use_home_tla` default of `tlc_chunk_test` | The patch no longer applied after the split of the USE homes (measured, `git apply --check`) |

## 4. The six needs

| Need | Held | Before | After |
| --- | --- | --- | --- |
| A change reruns only the checks that depend on it | Yes | U11 diff: 74 tests, 8002 s of test time. U12 diff: the same (measured, `tests(rdeps(//..., set(<changed files>)))` at `b6d76292`) | U11 and U12 diffs: 68 tests, 2644 s. Dropped: `it_OracleIT` 2038.8 s, `tla_ci_test` 1263.5 s, `it_UseSkillChecksIT` 1222.0 s, `it_ModelValidatorChecksIT` 783.1 s, `it_ShellIT` 140.2 s, two unit tests (measured on this branch, durations read from the log) |
| A green does not lie | Yes | Every test runs in the hermetic Linux sandbox, so a narrower input set fails red, not green (read, `.bazelrc`) | Each moved test passed on its narrower inputs (section 6). A fault row that a push skips runs in the nightly run |
| The agent's wait follows the size of its change | Yes | Critical path of the U11 tests: `it_OracleIT`, 2048.5 s (read). A change to one TLA+ skill or to `Emitter.java` waited for `it_TlaPluginSkillsIT`, 1208.7 s (read) | Longest U11 test: `it_ClaimHarnessTest`, 252.1 s (read). The longest skill target, `verify-tla-plugin-process`, took 197.5 s in a local parallel run where `it_ClaimHarnessTest` took 101.0 s (measured). A change to one skill waits for that skill only |
| No guarantee lost | Yes | 184 test targets, 42 fault rows | 192 test targets. The prototype CI split adds one, and eight skill targets replace one. 42 fault rows. No test is skipped, deleted or weakened. The six changed rows still apply, and each fails its command with its text |
| Checks that cannot depend on the diff run at a declared moment | Yes | All fault rows on every push | Rows whose command is more than a build or test of labels (buildgen `check`, `reproducible.sh`, `noop-build.sh`, aquery and query rows) run on every push, because they read the whole tree. Every row runs nightly. The reason is in `planted-fault.sh` and `full.yml` |
| A regression is refused automatically | Yes | Nothing refused a test that read every plugin or every skill | The visibility of each plugin home names its readers, so a new reader fails at analysis (`granularity-upward-edge` plants one). `//.claude:skills` is visible to `//ci` only. A new folder that a pattern input matches makes `buildgen check` report the BUILD file stale. `buildgen` refuses a module input that holds a test class source, and `u3a_generate_test` checks the test class libraries. `TlaPluginSkillsIT` fails when no sysprop names its skill |

## 5. Not in this pull request

- `it_UseSkillChecksIT` runs nine USE skills in one test (1222.0 s). The key `each` can split it as it split the TLA+ skills.
- The TLA+ skill targets all read `//plugins/TlaPlugin:exports`, so a change to the self-model reruns every skill, not only `verify-tla-plugin-model`.
- A change to a test resource or a helper of `:test_lib` reruns every test of its module.
- Fault rows that read the whole tree, such as `u4-timestamp` (504 s) and `u6-second-build` (252 s), could declare narrower inputs.
- The PR cache is capped at 3 GiB (`ci/check-cache-size.sh`). An evicted test result reruns its test on the next PR.
- `pr.yml` and `full.yml` both run the `gate-pr` tests after a merge.
- `it_ClaimHarnessTest` ran 252.1 s against its 300 s medium timeout (read).

## 6. Evidence

The before and after query outputs, the fault listings and the test logs are in the pull request comment.

Both columns use `tests(rdeps(//..., set(<files>)) except kind(test_suite, //...))`. A `test_suite` names its
tests and reruns nothing, and `tests()` expands it to every test that it names. Before the split, the query without
`except` gave the same counts (measured at `db2d494d`).

| Change | Before: tests, summed time, longest | After: tests, summed time, longest |
| --- | --- | --- |
| One line of `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/harness/ExprClaimsTest.java` | 46, 2524.8 s, `it_TlaPluginSkillsIT` 1208.7 s | 1, 119.8 s, `it_ExprClaimsTest` 119.8 s |
| One line of `.claude/skills/verify-tla-plugin-expr/expr_check.py` | 4, 1215.8 s, `it_TlaPluginSkillsIT` 1208.7 s | 4, 7.1 s plus the skill target (151.3 s locally), `it_TlaPluginSkillsIT_verify-tla-plugin-expr` |
| One line of `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | 64, 2544.9 s, `it_TlaPluginSkillsIT` 1208.7 s | 71, the same work in eight skill targets, `it_ClaimHarnessTest` 252.1 s |
| U11 and U12 diffs | 68, 2548.6 s, `it_TlaPluginSkillsIT` 1208.7 s | 75, the same work in eight skill targets, `it_ClaimHarnessTest` 252.1 s |

Durations come from the Full log of run 49587302113, except the skill targets, which ran locally. After the
one-line changes to `ExprClaimsTest.java` and `expr_check.py`, `bazel test //use-core/... //use-gui/...
//plugins/TlaPlugin/...` executed 2 of 118 tests (measured).
