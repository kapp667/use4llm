# The prototype CI runs as one Bazel test

`//prototypes/use-to-tla:tla_ci_test` runs `prototypes/use-to-tla/ci/tla-ci.sh`, the 32 steps of the prototype CI, as a `gate-pr` test of size `enormous`. The `tla-prototype` job of `pr.yml` is gone. The test copies the prototype folders into `$TEST_TMPDIR`. It takes the USE home from `//use-assembly:use_home` and the release tree from `@use_bin_7_5_0`. It calls no Maven. Its launcher puts the Python interpreter of the Bazel toolchain first on `PATH`, then the JDK toolchain. A container with no host `python3` therefore runs every step.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="use-home-dropped"></a>`use-home-dropped` | The line `"//use-assembly:use_home",` is removed from `prototypes/use-to-tla/BUILD.bazel` | `bazel test --config=ci //prototypes/use-to-tla:tla_ci_test` exits 3 with `missing input:` and a path that ends in `use-core-7.5.0.jar`. The log has no `mvn` and no `PASS ` line, so no step ran. The clean tree passes first | B5 | `scripts/ci-use-home-dropped.sh` |
| <a id="interpreter-path-removed"></a>`interpreter-path-removed` | The text `$S/{py}:` is removed from the `export PATH=` line of the launcher in `build/rules/tlc.bzl` | The test exits 3 with `FAIL decision_rates (exit 127` and a `python3` line that says `not found` or `No such file`, under the CI `PATH` | B7 | `scripts/ci-interpreter-off-path.sh` |
| <a id="unlabelable-file"></a>`unlabelable-file` | A file `prototypes/use-to-tla/x:y.txt` | `bazel query --config=ci //prototypes/use-to-tla:all` exits non-zero with `invalid label`. The clean tree loads the package first | B15 | `scripts/ci-unlabelable-file.sh` |

## Not driven by a journey

- The CI run of `tla_ci_test` asserts the 32 `PASS <step>` lines and `ALL TLA CHECKS PASS` (B2), the absence of `mvn.txt` (B3), the environment of the launcher (B4, B6), the clean source tree and the 500 MB bound (B9, B10), the `TLA_CI_KEEP` switch (B11) and the `e3` base from a download (B12, B13).
- Only the CI container checks the claim that no step calls `/usr/bin/python3` (B8). A run on a host that has that file cannot see the fault.
- `buildgen check` finds the files under `prototypes/use-to-tla/` that no target lists (B14). The `buildgen-*` journeys already drive it.

## How to get to it (user POV)

Run `bazel test --config=ci --test_output=all //prototypes/use-to-tla:tla_ci_test`. A cold run takes about 16 minutes.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. `use-home-dropped` and `interpreter-path-removed` build the USE home and run `tla_ci_test` as far as the fault. `unlabelable-file` loads the package and builds nothing. The measured times of the journeys are in `SKILL.md`, under "Shown to fail".
