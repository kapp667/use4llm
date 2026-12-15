# A change reruns only the tests that read it, and its verdict waits for no long test

Bazel reruns an action or a test when one of its declared inputs changes. Fine-grained targets keep
that set small (https://bazel.build/versions/8.4.2/configure/best-practices). Bazel keys a test
action on its runfiles, so a test reruns when one of its runfiles changes
(https://bazel.build/versions/8.4.2/reference/test-encyclopedia).

`rerun-scope` reads the runfiles of every test with `cquery --output=starlark`
(https://bazel.build/versions/8.4.2/query/cquery). Each row of `scripts/rerun-scope.tsv` names a
probe file, such as the TLA+ plugin jar or one skill, and the tests that may read it. A test that
reads the probe and matches no allowed pattern fails the journey. The table declares what depends
on what. Add a row or widen a pattern only with the reason in the commit message.

`wait-per-change` bounds the wait for the verdict of a one-file change. No test that a probe
reaches may have run longer than 300 s, the timeout of a `medium` test, in the given CI log. Split
or shard a longer test (https://bazel.build/versions/8.4.2/reference/be/common-definitions#test.shard_count).

The module graph of `build/model.toml` puts `use-core` below every plugin, so a plugin change must
reach no target of `//use-core`. `bazel query 'rdeps(//..., <target>)'` lists the targets that a
change to `<target>` reaches (https://bazel.build/versions/8.4.2/query/language).

A test names the USE home that holds the plugins it reads: `use_home_core`, `use_home_mv`, `use_home_tla`, or
`use_home` for both. A skill check names the skill folders it runs. The visibility of each USE home lists its
readers (https://bazel.build/versions/8.4.2/concepts/visibility), so a new reader of a plugin fails at analysis until
its package is added. Each test class compiles in a `java_library` of its own. A test class that names another test
class depends on the library of that class. A change to one test class reruns that test and the tests that name it.
`buildgen` refuses a module input that holds a test class source. Each TLA+ plugin skill runs as a target of its own
(key `each` in `build/model.toml`), so a change to one skill reruns that skill. A sysprop that only some test classes
read goes under `class_sysprops`, so a change to the file it names reruns only those classes.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="rerun-scope"></a>`rerun-scope` | A new `sh_test` in `ci` whose `data` is `//use-assembly:use_home` | The journey names `//ci:planted_rerun_test` under `a TLA+ plugin source`. Then the clean tree must name no test | `scripts/reruns.sh scope` |
| <a id="wait-per-change"></a>`wait-per-change` | In a copy of the CI log, the first test that a probe reaches takes 301 s | The journey names that test. Then the real log must name no test | `scripts/reruns.sh wait <CI job log>` |
| <a id="granularity-upward-edge"></a>`granularity-upward-edge` | A `filegroup` named `planted_edge` in `use-core/BUILD.bazel` lists `//plugins/TlaPlugin:TlaPlugin`. Then a `filegroup` named `planted_home` in `use-gui/BUILD.bazel` lists `//use-assembly:use_home` | The query `//use-core/... intersect rdeps(//..., //plugins/TlaPlugin:TlaPlugin)` prints `//use-core:planted_edge`, and `bazel build --nobuild //use-gui:planted_home` fails with `is not visible`. The clean tree prints nothing first, and its only tests outside `//plugins/TlaPlugin` that read the plugin are the plugin's skills, the steps chunks, the release checks and `//ci:check_inputs_test`. A change to `ExprClaimsTest.java` reruns `//plugins/TlaPlugin:it_ExprClaimsTest` only. A change to `verify-tla-plugin-expr/expr_check.py` reruns `it_TlaPluginSkillsIT_verify-tla-plugin-expr` and the `//ci` checks that read every skill | `scripts/granularity.sh` |

## How to get to it (user POV)

Run `bazel query 'tests(rdeps(//..., //plugins/TlaPlugin:TlaPlugin))'` to see which tests a plugin change can reach.

## Driving it with the journey scripts

- Run `bash scripts/reruns.sh scope`. It runs `cquery` twice and builds nothing.
- Download the log of the test step of the latest Full run with
  `gh api repos/kapp667/use4llm/actions/jobs/<job id>/logs`. Then run `bash scripts/reruns.sh wait <log>`.
- Run `bash scripts/granularity.sh`. It runs `bazel query` and one analysis, and builds nothing.

## Gotchas

- `//use-assembly:use_home` holds every plugin jar. Every test that reads it reruns on a change to
  any plugin, so only the packages in its visibility may read it.
- `bazel query 'rdeps(...)'` works on targets and counts too many tests. The 14
  `//prototypes/use-to-tla/ci:chunk_*` tests depend on the plugin target, but their runfiles hold no
  plugin jar, so `rerun-scope` does not name them. Row `u5-reruns.patch` of
  `build/faults/faults.tsv` proves in CI that their TLC actions do not rerun.
- A jar built from the probe can come out unchanged, and then the tests that read only that jar hit
  the cache. The probe patterns name the jar of the module itself, so the count is exact for a
  change to the module's code.
- `wait-per-change` reads `(cached)` lines too. Their time is the time of the run that made the result.
- `bazel query` does not check visibility, so the planted edge of `granularity-upward-edge` needs no
  `visibility` change. `cquery` does check it, so the planted test of `rerun-scope` sits in `ci`,
  which may see `use_home`. The planted reader of `granularity-upward-edge` sits in `use-gui`, which may not.
