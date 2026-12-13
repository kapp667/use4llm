# Every Maven test runs under Bazel

Every Maven test suite is a Bazel test target at the gate level that Maven ran it at. A `*Test`
class of Surefire is a `unit_<Class>` target, and a Failsafe `*IT` class is an `it_<Class>`
target tagged `gate-pr` unless a `[[gate]]` row of `build/model.toml` says otherwise. A test target
with no test, or with a skipped test that `allowed_skips` does not list, fails. Paths that Maven
gave as `target/...` map to `$TEST_TMPDIR`, and paths to tracked files map to runfiles. `use_home`
holds the USE jar and the plugin jars that the integration tests start. Tests run with the build's
own JDK and Python.

`bazel test //... --config=ci` runs every target. The CI `ci` job runs it with
`--test_tag_filters=gate-pr,-host`. A second step runs the tests tagged `host` with `--config=host`
and `U1_SOURCE_ROOT` set to the checkout.

## Sub-features

| Anchor | Fault | Command | Expected | Claim | Journey |
| --- | --- | --- | --- | --- | --- |
| <a id="empty-test-class"></a>`empty-test-class` | A planted `PlantedEmptyTest` in use-core with its only test method removed | `bazel test --config=ci //use-core:unit_PlantedEmptyTest` | Exit 3 with `junit5_test: no test found in org.tzi.use.planted.PlantedEmptyTest`. The class with its test method passes first | A2 | `scripts/tests-empty-test-class.sh` |
| <a id="skip-not-allowed"></a>`skip-not-allowed` | A planted `PlantedSkipTest#skipped` that calls `assumeTrue(false)`, with no `allowed_skips` entry | `bazel test --config=ci //use-core:unit_PlantedSkipTest` | Exit 3 with `junit5_test: skipped and not in allowed_skips: [org.tzi.use.planted.PlantedSkipTest#skipped]`. With the entry `org.tzi.use.planted.PlantedSkipTest#skipped` in `allowed_skips` of the module and the files regenerated, the target passes | A3 | `scripts/tests-skip-not-allowed.sh` |
| <a id="foreign-launcher"></a>`foreign-launcher` | The `console` of `use-core:unit_StringUtilTest` changed to the launcher of the `m2_tla` resolution | `bazel test --config=ci //use-core:unit_StringUtilTest` | Exit 3 with `NoSuchMethodError`. The test never passes on the wrong launcher | A6 | `scripts/tests-foreign-launcher.sh` |
| <a id="it-class-left-out"></a>`it-class-left-out` | The `includes` of the `it` suite of use-core emptied in `build/model.toml` | `bazel run --config=ci //tools/buildgen` | Exit 2, and the output names `OCLExpressionIT`. The generator refuses a tracked `*IT.java` that no suite selects | C10 | `scripts/tests-it-class-left-out.sh` |
| <a id="it-class-as-unit"></a>`it-class-as-unit` | A `unit_TlaCommandTest` target added to `plugins/TlaPlugin/BUILD.bazel`, a copy of `it_TlaCommandTest` without the `tla.plugin.jar` property | `bazel test --config=ci //plugins/TlaPlugin:unit_TlaCommandTest` | Exit 3 with `tla.plugin.jar is not set` | C9 | `scripts/tests-it-class-as-unit.sh` |
| <a id="plugin-jar-left-out"></a>`plugin-jar-left-out` | `"//plugins/TlaPlugin:TlaPlugin_plugin": "TlaPlugin.jar"` removed from `named_plugins` in the `use_home` rule of `use-assembly/BUILD.bazel` | `bazel test --config=ci //plugins/TlaPlugin:it_TlaCommandTest` | Exit 3 with `NoSuchFileException` naming `TlaPlugin.jar` | C3 | `scripts/tests-plugin-jar-left-out.sh` |
| <a id="tmpdir-unmapped"></a>`tmpdir-unmapped` | `TMPDIR`, `java.io.tmpdir` and `tla.work` in `plugins/TlaPlugin/BUILD.bazel` set to relative `target` paths, as Maven gave them | `bazel test --config=ci //plugins/TlaPlugin:it_TlaCommandTest` | Exit 3 with `NoSuchFileException: target/`. The generated files map these values to `$TEST_TMPDIR` | B10 | `scripts/tests-tmpdir-unmapped.sh` |
| <a id="archunit-empty-tree"></a>`archunit-empty-tree` | The class tree that `ArchitectureTest` imports replaced by an empty folder, in both the folder branch and the jar branch | `bazel test --config=ci //plugins/TlaPlugin:it_ArchitectureTest` | Exit 3 with `the shell is in the import`. An empty tree fails and never passes | C8 | `scripts/tests-archunit-empty-tree.sh` |
| <a id="test-only-skew"></a>`test-only-skew` | `junit:junit:4.13.2` added to `classpath.test` of `plugins/use-skill-checks` in `build/model.toml`, and the files regenerated | `bazel build --config=ci //plugins/use-skill-checks:policy` | Exit 1 with `junit:junit` in the output. The policy target of a test-only module compares the test classpath both ways | B7 | `scripts/tests-test-only-skew.sh` |
| <a id="zip-plugin-jar-source"></a>`zip-plugin-jar-source` | The `TlaPlugin.jar` of the release zip taken from `//plugins/TlaPlugin:TlaPlugin` instead of `//plugins/TlaPlugin:TlaPlugin_plugin` in `use-assembly/BUILD.bazel` | `bazel test --config=ci //plugins/assembly-checks:it_AssemblyChecksIT` | Exit 3 with `differs from the jar the build made`. The clean tree passes first. The test compares each `lib/plugins/<jar>` of the zip with the `plugin_jar` output that a system property names | A20 | `scripts/tests-zip-plugin-jar-source.sh` |

The case `exclusion-removed` of [version-skew](version-skew.md) also belongs to this promise. U3
restores it.

## Not driven by a journey

- The count of cases per module is compared with the frozen Maven reports by
  `plugins/docs/bazel-migration/run/checks/test-parity.py`. This skill does not run it.
- The `gate-*` tag of every test target is asserted by `//tools/buildgen:u3_tree_test`. The host
  step of `.github/workflows/pr.yml` ("Run the tests that read the checkout on the host") runs it with
  `u1_tree_test` and `u2_tree_test`. All three carry the `gate-pr` and `host` tags.

## How to get to it (user POV)

Run `bazel test --config=ci //use-core:unit //plugins/TlaPlugin:it`. Add
`--test_tag_filters=gate-pr,-host` to run the gate of a pull request.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
