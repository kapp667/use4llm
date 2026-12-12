# The build keeps Error Prone and lint

TlaPlugin compiles with Error Prone and `-Xlint:all -Werror`, as the Maven build did. The generator reads the settings from `build/model.toml`. A main library with `errorprone = true` gets these settings:

- `plugins = ["//build/java:errorprone"]`.
- The `javacopts` `-Xlint:all`, `-Werror`, `-XDcompilePolicy=simple` and `--should-stop=ifError=FLOW`.
- One quoted `javacopts` element: `'-Xplugin:ErrorProne <flags>'`.

Test libraries and every other module get neither setting. The CI job `ci` also dumps the Javac actions and runs `//build:ep_aquery` on the dump. The test `//plugins/TlaPlugin:gate_test` compiles two planted sources with the module's flags.

Every journey of this feature runs with the `PATH` of the CI container, which has no `java`, `python3` or compiler. `VERIFY_BUILD_CI_PATH` names that folder. When the variable is unset, `scripts/lib-u2.sh` makes one.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="planted-dropped-result"></a>`planted-dropped-result` | `DropsResult.java` copied into TlaPlugin's main sources | `bazel build --config=ci //plugins/TlaPlugin:TlaPlugin` exits 1 with `DropsResult.java:6: error: [CheckReturnValue] The result of` | A7 | `scripts/ep-dropped-result.sh` |
| <a id="planted-unused-local"></a>`planted-unused-local` | `UnusedLocal.java` copied into the main sources | exit 1 with `UnusedLocal.java:6: error: [UnusedVariable] The local variable 'x' is never read` | A8 | `scripts/ep-unused-local.sh` |
| <a id="raw-type"></a>`raw-type` | A class with a raw `java.util.List` in the main sources | exit 1 with `RawProbe.java:7: warning: ... raw type` and `warnings found and -Werror specified` | A9 | `scripts/ep-lint-raw-type.sh` |
| <a id="jvm-opts-empty"></a>`jvm-opts-empty` | `jvm_opts = []` in `build/java/BUILD.bazel` | exit 1 with `IllegalAccessError`: Error Prone cannot open the javac modules | A10 | `scripts/ep-jvm-opts-empty.sh` |
| <a id="unquoted-plugin"></a>`unquoted-plugin` | The quotes removed from the `-Xplugin:ErrorProne` argument, with `DropsResult.java` in the sources | The unquoted build exits 0, because Bazel splits the argument and the builder drops the flags. The quoted build exits 1 with `[CheckReturnValue]` | A6 | `scripts/ep-unquoted-plugin.sh` |
| <a id="plugin-argument-removed"></a>`plugin-argument-removed` | The `-Xplugin:ErrorProne` line deleted from `plugins/TlaPlugin/BUILD.bazel` | `//build:ep_aquery` exits 1 with `//plugins/TlaPlugin:TlaPlugin: ep_on action carries no -Xplugin:ErrorProne`. It exits 0 on the clean tree | A13a | `scripts/ep-aquery-no-plugin.sh` |
| <a id="default-builder"></a>`default-builder` | `VANILLA_TOOLCHAIN_CONFIGURATION` replaced by `DEFAULT_TOOLCHAIN_CONFIGURATION` in `build/java/BUILD.bazel` | `//build:ep_aquery` exits 1 and names `JavaBuilder_deploy.jar` | A13c | `scripts/ep-aquery-default-builder.sh` |
| <a id="dump-without-param-files"></a>`dump-without-param-files` | A Javac action whose command line names a param file that the dump does not hold | `//build:ep_aquery` exits 1 with `dump has no param file contents` | A13d | `scripts/ep-aquery-no-param-files.sh` |
| <a id="moved-to-ep-off"></a>`moved-to-ep-off` | TlaPlugin set to `"errorprone": false` in `build/generated/expected.json` | `bazel test --config=ci //plugins/TlaPlugin:gate_test` fails with `errorprone` in its output | A15 | `scripts/ep-gate-test-moved-off.sh` |
| <a id="test-sources-clean"></a>`test-sources-clean` | none: `bazel aquery` on the `test_lib` Javac action | The action has no `-Xplugin:ErrorProne` and no `-Werror`. The TlaPlugin action has the plugin | K6 | `scripts/ep-test-sources-clean.sh` |

The `ep_aquery` journeys cover three of the four faults of claim A13. The fault `error_prone_core`
at another version (A13b) has no journey.

## How to get to it (user POV)

1. On a tree that holds a planted source, run `bazel build --config=ci //plugins/TlaPlugin:TlaPlugin`.
2. Run `bazel aquery --config=ci --include_param_files --output=jsonproto 'mnemonic(Javac, //...)' > dump.json`.
3. Run `bazel run --config=ci //build:ep_aquery -- dump.json`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
