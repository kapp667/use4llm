# The generator audit refuses every hand change to the build

`bazel run //tools/buildgen -- check` reads the committed tree through `git archive HEAD`. It
prints one line `buildgen check: <rule>: <path>` per finding. It exits 1 when it finds any, and 0 with no
output on a clean tree. The CI job `ci` runs it first, so a finding fails `verdict`.

## Sub-features

Each journey plants one fault in a clone of the commit under test and commits it. It checks the
exit code and the finding line. It then restores the tree and checks that `check` passes again.

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="hand-edited-build-file"></a>`hand-edited-build-file` | A line added to a generated `BUILD.bazel` | exit 1, `stale` | B21 | `scripts/buildgen-hand-edited-build-file.sh` |
| <a id="pom-re-added"></a>`pom-re-added` | `pom.xml` at the root | exit 1, `maven-file: pom.xml` | B22 | `scripts/buildgen-pom-re-added.sh` |
| <a id="hand-written-java-library"></a>`hand-written-java-library` | A `BUILD.bazel` with a `java_library` in a new package | exit 1, `unowned-build-file` | B23 | `scripts/buildgen-hand-written-java-library.sh` |
| <a id="script-without-target"></a>`script-without-target` | `tools/foo.sh`, which no target and no `[[uncovered]]` row owns | exit 1, `uncovered-source` | B24 | `scripts/buildgen-script-without-target.sh` |
| <a id="upstream-pom-row"></a>`upstream-pom-row` | The row `"use-gui/pom.xml"` of the `[upstream_pom]` table in `build/model.toml` gets the value `zz` | exit 2, `buildgen: refused: upstream_pom[use-gui/pom.xml]: expected a git blob sha`. The clean tree passes first | U7 A3 | `scripts/buildgen-table-bad-blob.sh` |
| <a id="archived-repo"></a>`archived-repo` | The `url` line of `tla2tools.jar` in `build/model.toml` and in the generated `MODULE.bazel` names `kapp667/use4llm-plugins`, the archived repository. The scope check plants the same name on a workflow line | exit 1, `buildgen check: archived-repo: build/model.toml: line <n> names kapp667/use4llm-plugins` and the same line for `MODULE.bazel`. The clean tree passes first and after the restore. A file outside the scope, such as a document or a hook, passes | U8 E11 | `scripts/buildgen-archived-url.sh`, `scripts/buildgen_audit_scope.py` case `archived-repo-named` |

The `archived-repo` rule reads file contents. It refuses any line that holds `kapp667/use4llm-plugins`
in a file under `.github/`, `ci/` or `use-assembly/`, in `build/model.toml`, in a `pom.xml`, and
in a build file (`BUILD`, `BUILD.bazel`, `MODULE.bazel`, `MODULE.bazel.lock`, `.bazelrc`,
`.bazelversion`, `*.bzl`, `*_install.json`, `WORKSPACE*`). Documents, hooks and `prototypes/` are out
of its scope. `plugins/docs/bazel-migration/run/checks/archived-repo.sh` uses the same scope.

The script fault uses `tools/foo.sh`, not `ci/foo.sh`. The model defers `ci/**` to U6 with an
`[[uncovered]]` row, so `ci/foo.sh` is owned.

## Over a scope

`scripts/buildgen_audit_scope.py <checkout>` checks the audit on every combination of six
faults on the fixture `tools/buildgen/fixtures/base`. The faults are a generated file edited, a
`pom.xml` re-added, a hand-written `BUILD.bazel`, a script that no target owns, an
`[[uncovered]]` glob that matches nothing, and a workflow line that names the archived repository. That is 64 trees. For each tree, `check` must print
exactly the findings of the planted faults and exit 1. On the clean tree it must print nothing and
exit 0. The coverage record in [the skill](../SKILL.md#coverage-record) holds the scope, its
assumptions and the broken variant that fails it.

## How to get to it (user POV)

From a clean checkout, run `bazel run //tools/buildgen -- check`. The journeys commit each fault,
because `check` reads `HEAD`.

## Proof

The journey prints `PASS: <name>` and exits 0. The scope script prints
`SCOPE PASS: 64/64 trees give exactly their planted findings` and exits 0.
