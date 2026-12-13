# Jar entries match the Maven base

`//use-assembly:release_zip` builds `bazel-bin/use-assembly/use-7.5.0-use-bin.zip`. `//use-assembly:release_entries_test` compares the sorted entries of that zip, and of the four jars inside it, with the Maven lists recorded in `build/baseline/entries/`. The four jars are `use-core-7.5.0.jar`, `use-gui.jar`, `TlaPlugin.jar` and `ModelValidatorPlugin.jar`. The test ignores `META-INF/maven/**`. It reports any other entry that is missing or extra, a file mode that differs from 0755 for `bin/*` and directories and 0644 for the rest, a manifest key that differs, and any `lombok/` entry in a plugin jar. `build/generated/THIRD-PARTY.txt` must equal the file in the zip, and `buildgen check` finds a hand edit of it. Two cold builds of the zip from two exports of `HEAD` must give one sha256.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="module-info-left-out"></a>`module-info-left-out` | The `module-info.class` lines deleted from `use-core/BUILD.bazel` | `bazel test --config=ci //use-assembly:release_entries_test` fails with `use-core-7.5.0.jar: missing module-info.class`. The restored tree passes | B9 | `scripts/entries-module-info-left-out.sh` |
| <a id="extra-package-info"></a>`extra-package-info` | An annotated `package-info.java` added for `org.tzi.use.uml.sys` | The test fails and reports `package-info.class` as extra | B9 | `scripts/entries-extra-package-info.sh` |
| <a id="lombok-in-plugin-jar"></a>`lombok-in-plugin-jar` | `@m2_gui//:org_projectlombok_lombok` added to the `deps` of `TlaPlugin_plugin` in `plugins/TlaPlugin/BUILD.bazel` | The test fails and names `lib/plugins/TlaPlugin.jar` and `lombok/`. A plugin jar never holds a provided dependency | A11, R11 | `scripts/entries-lombok-in-plugin-jar.sh` |
| <a id="extra-zip-entry"></a>`extra-zip-entry` | A `[release].layout` row in `build/model.toml` that puts one more file at `extra.txt`, and the files regenerated | The test fails with `extra use-7.5.0/extra.txt` | A12 | `scripts/entries-extra-zip-entry.sh` |
| <a id="bin-use-mode"></a>`bin-use-mode` | The `bin/use` row of `[release].layout` at mode 0644, and the files regenerated | The test fails with `use-7.5.0/bin/use: mode 0644, want 0755` | A13 | `scripts/entries-bin-use-mode.sh` |
| <a id="optional-dep"></a>`optional-dep` | `optional = true` removed from the `org.eclipse.jdt:org.eclipse.jdt.annotation` dependency of use-core in `build/model.toml`, and the files regenerated | The test fails with `use-gui.jar: extra org/eclipse/jdt`. An optional dependency stays off the runtime classpath of its dependents | A16 | `scripts/entries-optional-dep-leaks.sh` |
| <a id="reproducible-zip"></a>`reproducible-zip` | A Starlark rule that writes `date` into `buildtime.txt`, a `[release].layout` row that puts the file in the zip, and the files regenerated and committed | `reproducible.sh` exits 1 with `FAIL: the two builds differ` and names `use-7.5.0-use-bin.zip`. The clean tree prints `PASS: 1 artifacts identical` first | B5 | `scripts/entries-timestamp-in-zip.sh` |
| <a id="layout-refusal"></a>`layout-refusal` | A `[release].layout` row whose `to` is `../outside.txt` | `bazel run --config=ci //tools/buildgen` exits 2 with `buildgen: refused: release.layout[0]` | model keys | `scripts/entries-layout-outside-root.sh` |
| <a id="third-party-fresh"></a>`third-party-fresh` | One line appended to `build/generated/THIRD-PARTY.txt` by hand | `bazel run --config=ci //tools/buildgen -- check` exits 1 with `buildgen check: stale: build/generated/THIRD-PARTY.txt`. The clean tree passes first | A4, A5 | `scripts/entries-third-party-hand-edit.sh` |

U4 retired the case `pending-u4`. The test compares `use-gui.jar` and `ModelValidatorPlugin.jar` and prints no `pending` line, so no journey checks for one.

## Not driven by a journey

- The count of entries and the manifest keys of each jar (A2, A6 to A8, A17) are asserted by `release_entries_test` on the clean tree. A journey that plants one fault covers the failure path of each kind of line.
- The `pkg_zip` timestamp default (B6) is a read of the `pkg_zip` rule, not a behavior of this build.

## How to get to it (user POV)

Run `bazel test --config=ci --test_output=all //use-assembly:release_entries_test`. Run `bazel build --config=ci //use-assembly:release_zip` to get the zip.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
