# The CI checks are tests and binaries of the build

The promise is that each check of the old `light` job and each git check fails the build for its fault, under the PATH of the CI container. `//ci:lint_test`, `//ci:actionlint_test` and `//ci:links_test` are `gate-pr` tests. Each runs a tool that the build downloads with a locked checksum: `shellcheck`, `ruff`, `actionlint`, `lychee` or `jq`. `//ci:hygiene` and `//ci:role_split` read the git history, so the job starts them with `bazel run`. Started outside `bazel run`, they exit 2 with `run me with bazel run`. Two more checks keep the upstream intake honest. `bazel run //tools/buildgen -- import-pom <pom> <blob>` carries an upstream POM change into `build/model.toml`, and `bazel run //ci:upstream_pom_sync -- <range>` fails when a cherry-picked commit changed a `pom.xml` and the model did not follow.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="actionlint"></a>`actionlint` | `runs-on: ubuntu-latest` becomes `ubuntu-latst` in `pr.yml` | `bazel test --config=ci //ci:actionlint_test` exits 3 with `label "ubuntu-latst" is unknown`. The clean tree passes first | A11 | `scripts/ci-actionlint-bad-label.sh` |
| <a id="download-checksum"></a>`download-checksum` | The last digit of the `shellcheck` sha256 changes in `build/model.toml`, and the generator regenerates `MODULE.bazel` | `bazel build --config=ci --lockfile_mode=update //ci/...` exits 1 with `Checksum was`. The clean tree builds first | A2 | `scripts/ci-download-sha-digit.sh` |
| <a id="git-role-split"></a>`git-role-split` | One commit adds a file under `use-core/src/main` and one under `use-core/src/test` | `bazel run --config=ci //ci:role_split -- HEAD~1 HEAD` exits 1 and names the commit, `planted fault`. The clean range passes first | A18 | `scripts/ci-git-role-split.sh` |
| <a id="git-hygiene"></a>`git-hygiene` | One commit message holds a session link | `bazel run --config=ci //ci:hygiene -- HEAD~1..HEAD` exits 1 and names the commit and the session link. The binary run as `bazel-bin/ci/hygiene` exits 2 with `run me with bazel run`. The clean range passes first | A17 | `scripts/ci-git-session-link.sh` |
| <a id="links"></a>`links` | `README.md` gets a link to `docs/missing.html` | `bazel test --config=ci //ci:links_test` exits 3 and names `docs/missing.html` | A12 | `scripts/ci-links-dead-link.sh` |
| <a id="lint-shellcheck"></a>`lint-shellcheck` | `ci/x.sh` with an unquoted `$1` | `bazel test --config=ci //ci:lint_test` exits 3 with `SC2086` | A10 | `scripts/ci-lint-unquoted-arg.sh` |
| <a id="lint-ruff"></a>`lint-ruff` | `ci/x.py` with an unused import | `//ci:lint_test` exits 3 with `F401` | A10 | `scripts/ci-lint-unused-import.sh` |
| <a id="upstream-pom-unmapped"></a>`upstream-pom-unmapped` | A new blob of `use-core/pom.xml` with another `artifactId` | `bazel run --config=ci //tools/buildgen -- import-pom use-core/pom.xml <blob>` exits 2 with `buildgen: refused: use-core/pom.xml /project/artifactId[1]: outside the closed mapping list`, and no file changes. A blob that adds only a comment passes first and changes one line of `build/model.toml` | U7 A11 | `scripts/ci-import-pom-unmapped.sh` |
| <a id="upstream-pom-dropped"></a>`upstream-pom-dropped` | An empty commit that carries the `(cherry picked from commit 4561feb5...)` line of an upstream commit that changes two POMs, with the `upstream_pom` rows unchanged | `bazel run --config=ci //ci:upstream_pom_sync -- HEAD~1..HEAD` exits 1 with one `upstream_pom_sync: ... the upstream POM change was dropped` line for `use-core/pom.xml` and one for `use-gui/pom.xml`. The same pick with both rows at the new blobs prints `UPSTREAM POM SYNC OK (2 POM changes)` first | U7 A22 | `scripts/ci-pom-dropped-by-git-rm.sh` |

## Not driven by a journey

- The tests that read the checkout carry the `host` tag. They run on the host in a second `bazel test` step, with `U1_SOURCE_ROOT` set. `//ci:workflow_shape_test` checks that the step exists. No journey runs the host tests.
- Each other `bazel run //ci:<name>` binary has a unit test under `//ci` with its own fixtures.
- The row `u7-pom-dropped.patch` of `build/faults/faults.tsv` plants the dropped change in `//build/faults:all`. The journey `upstream-pom-dropped` drives the same check on a plain clone.
- `//ci:upstream_intake_test`, `//ci:upstream_watch_test` and `//tools/buildgen:u7a_intake_test` run the intake pick and the watch report on fixture repositories. No journey drives them.

## How to get to it (user POV)

Run `bazel test --config=ci //ci:lint_test //ci:actionlint_test //ci:links_test` for the file checks. Run `bazel run --config=ci //ci:hygiene -- origin/develop..HEAD` and `bazel run --config=ci //ci:role_split -- origin/develop HEAD` for the git checks.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. The journeys run under the PATH of the CI container, with the mount pair that `scripts/lib-u6.sh` sets. The measured times are in `SKILL.md`, under "Shown to fail".
