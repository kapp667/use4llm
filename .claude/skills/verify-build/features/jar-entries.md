# Jar entries match the Maven base

`//use-assembly:release_entries_test` compares the sorted entries of `//use-core:use-core` and `//plugins/TlaPlugin:TlaPlugin` with the Maven jars recorded in `build/baseline/entries/`. The test ignores `META-INF/maven/**`. It reports any other entry that is missing or extra. It lists `use-gui.jar` and `ModelValidatorPlugin.jar` as `pending U4`, because no Bazel target builds them yet. A pending jar never passes.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="module-info-left-out"></a>`module-info-left-out` | The `module-info.class` lines deleted from `use-core/BUILD.bazel` | `bazel test --config=ci //use-assembly:release_entries_test` fails with `use-core-7.5.0.jar: missing module-info.class`. The restored tree passes | B9 | `scripts/entries-module-info-left-out.sh` |
| <a id="extra-package-info"></a>`extra-package-info` | An annotated `package-info.java` added for `org.tzi.use.uml.sys` | The test fails and reports `package-info.class` as extra | B9 | `scripts/entries-extra-package-info.sh` |
| <a id="pending-u4"></a>`pending-u4` | none | The test passes and prints `pending U4` for `use-gui.jar` and `ModelValidatorPlugin.jar`, with no `PASS` or `ok` line for either | B9 | `scripts/entries-pending-u4.sh` |

U4 restores the comparison of the two pending jars.

## How to get to it (user POV)

Run `bazel test --config=ci --test_output=all //use-assembly:release_entries_test`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
