# An undeclared input fails in the sandbox

The hermetic Linux sandbox gives an action only its declared inputs and the mount pairs of
`.bazelrc`. `--spawn_strategy=linux-sandbox` fails instead of falling back to a weaker sandbox
(https://bazel.build/versions/8.4.2/docs/sandboxing, https://bazel.build/versions/8.4.2/basics/hermeticity).

## Sub-features

| Anchor | Fault | Expected | Proof |
| --- | --- | --- | --- |
| <a id="unsandboxed-is-uncached"></a>`unsandboxed-is-uncached` | Tag `no-sandbox` added to `//ci:role_split_test` | The journey names the test. Then the clean tree must name none | `scripts/test-tags.sh unsandboxed`. No CI check proves it |
| <a id="undeclared-read"></a>`undeclared-read` | `declared.txt` dropped from the `data` of `//build/probe:undeclared_read_test` | The probe fails with `FAIL` | Row `u1-probe-declared-file.patch` of `build/faults/faults.tsv`, run by the step "Check that every planted fault is caught" of `full.yml` |

## How to get to it (user POV)

Run `PROBE_SOURCE_ROOT=$PWD bazel test --config=ci --test_output=all //build/probe:undeclared_read_test`.

## Driving it with the journey scripts

Do not drive it. The probe runs at the `gate-pr` level on every pull request, and
`ci/check-runners.sh` in `pr.yml` fails when a runner other than `linux-sandbox` ran an action.
The rows `u1-sandbox-flags.patch` and `u1-spawn-strategy.patch` prove that `//ci:workflow_shape_test` keeps the flags.

## Gotchas

- Files under the mount pairs of `.bazelrc`, such as `/usr` and `/etc`, stay visible and are not
  tracked. The cache does not see a change to them (https://bazel.build/versions/8.4.2/remote/caching).
