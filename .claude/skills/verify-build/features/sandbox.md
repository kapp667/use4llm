# Every action runs in the hermetic Linux sandbox

`--config=ci` runs every action under `linux-sandbox` with the hermetic sandbox. The probe
`//build/probe:undeclared_read_test` reads one declared file and one undeclared file of the source
tree. It passes only when the undeclared read fails with `No such file`, and exits 3 otherwise.
The CI job `ci` also runs `ci/check-runners.sh`, which reads the process summary of its logs. It fails
when a runner other than `linux-sandbox` ran an action.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="sandbox-off"></a>`sandbox-off` | `--noexperimental_use_hermetic_linux_sandbox` after a passing run | The probe exits 3 with its PASS in the cache, and again without `PROBE_SOURCE_ROOT` | D2, D5, D6 | `scripts/probe-sandbox-off.sh` |
| <a id="processwrapper"></a>`processwrapper` | `--spawn_strategy=processwrapper-sandbox` | The probe exits 3 | D3 | `scripts/probe-processwrapper.sh` |
| <a id="declared-file-dropped"></a>`declared-file-dropped` | `declared.txt` removed from the probe's `data` | The probe exits 3 | D4 | `scripts/probe-declared-file-dropped.sh` |
| <a id="spawn-strategy-removed"></a>`spawn-strategy-removed` | `--spawn_strategy=linux-sandbox` removed from `.bazelrc` | The runner check of `pr.yml` fails and names `worker` | D7 | `scripts/spawn-strategy-removed.sh` |

`spawn-strategy-removed` extracts the build step and the runner check from
`.github/workflows/pr.yml` and runs them as written. The runner check is the step that calls
`ci/check-runners.sh` on `build.log` and `test.log`. A `bazel` script on `PATH` stands in for the
workflow's Bazelisk and gives each phase a cold disk cache. It is the slowest journey, because it
builds `//...` twice.

## How to get to it (user POV)

Run `PROBE_SOURCE_ROOT=$PWD bazel test --config=ci --test_output=all //build/probe:undeclared_read_test`.

## Proof

The journey prints `PASS: <name>` and exits 0.
