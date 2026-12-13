# Every CI action outside Bazel is listed, and the workflows keep their shape

The promise is that `ci/outside-bazel.tsv` names every `run:` command of `pr.yml` job `ci`, `full.yml` job `full` and `upstream-intake.yml` job `pick` that does not start with `bazel `, with its reason and a measured time. The promise also covers the shape that the build relies on. `//ci:workflow_shape_test` reads every workflow and `.bazelrc`. It fails on a new command outside Bazel, a Maven call in any workflow, a skipped validation, a removed container or flag, and a setup that differs between `pr.yml` and `full.yml`.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="unlisted-run-line"></a>`unlisted-run-line` | A new step `run: python3 ci/foo.py` in `pr.yml` | `bazel test --config=ci //ci:workflow_shape_test` exits 3 with `not in ci/outside-bazel.tsv`. The clean tree passes first | B5, F4 | `scripts/shape-unlisted-run-line.sh` |
| <a id="maven-call"></a>`maven-call` | A new step `run: ./mvnw -q verify` in `pr.yml` | The test exits 3 with `pr.yml:<line>: calls Maven` | B8, E1 | `scripts/shape-mvn-readded.sh` |
| <a id="upstream-maven-call"></a>`upstream-maven-call` | A line `./mvnw -B verify` after the `pick` line of `upstream-intake.yml` | The test exits 3 with `upstream-intake.yml:<line>: calls Maven` | U7 B6 | `scripts/shape-upstream-maven.sh` |
| <a id="norun-validations"></a>`norun-validations` | `--norun_validations` added to the build step of `pr.yml` | The test exits 3 with `pr.yml: --norun_validations skips the validation actions` | B3, F2 | `scripts/shape-norun-validations.sh` |
| <a id="container-removed"></a>`container-removed` | The `image: ubuntu:24.04@sha256:...` line removed from `pr.yml` | The test exits 3 with `job ci runs bazel outside the pinned ubuntu:24.04 container` | B2, F5 | `scripts/shape-container-removed.sh` |
| <a id="filter-removed"></a>`filter-removed` | `--test_tag_filters=gate-pr,gate-full,-host` removed from the `bazel test` lines of `full.yml` | The test exits 3 with `selects no allowed tag filter` | B4, F3 | `scripts/shape-full-filter-removed.sh` |
| <a id="flag-removed"></a>`flag-removed` | `common:linux --experimental_use_hermetic_linux_sandbox` removed from `.bazelrc` | The test exits 3 with `.bazelrc: missing <flag>` | B6 | `scripts/shape-bazelrc-flag-removed.sh` |
| <a id="setup-differs"></a>`setup-differs` | The Bazelisk sha256 changed in `full.yml` only | The test exits 3 with `setup steps of full.yml:full differ from pr.yml:ci` | B7 | `scripts/shape-bazelisk-sha-differs.sh` |

Each journey runs `//ci:workflow_shape_test` on the clean tree first. The rows `u6-python3-ci-foo-py.patch`, `u6-container-line.patch`, `u6-norun-validations.patch` and `u6-tag-filter.patch` of `build/faults/faults.tsv` plant four of these faults in `//build/faults:all`.

## Not driven by a journey

- A failing check fails `verdict` (claim D10). `verdict` is a job of `pr.yml` that fails unless `ci` succeeded. No journey plants a failing check. `//ci:workflow_shape_test` reads the job and its `needs`. A red pull request is the only run that shows the effect.

## How to get to it (user POV)

Run `bazel test --config=ci --test_output=all //ci:workflow_shape_test`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. The measured times are in `SKILL.md`, under "Shown to fail".
