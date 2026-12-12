# The generator runs on the hermetic Python toolchain

`.bazelrc` sets `bootstrap_impl=script`, so `//tools/buildgen` starts on the interpreter of the
`rules_python` toolchain, not on the host's `python3`. The CI container has no `python3`.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="system-python"></a>`system-python` | `bootstrap_impl=system_python` in `.bazelrc`, with no `python*` on `PATH` | `bazel run //tools/buildgen -- check` exits 127 with `python3': No such file or directory`. On the clean tree it exits 0 with the same `PATH` | D8 | `scripts/bootstrap-system-python.sh` |

## How to get to it (user POV)

Run `bazel run //tools/buildgen -- check` with a `PATH` that has no `python3`.

## Proof

The journey prints `PASS: <name>` and exits 0.
