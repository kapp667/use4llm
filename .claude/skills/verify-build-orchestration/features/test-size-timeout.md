# Each test's size and timeout fit its run time

A test's `size` implies its `timeout`: small is short (60 s), medium is moderate (300 s), large is
long (900 s), and enormous is eternal (3600 s). Each timeout also has a lower bound: moderate 30 s,
long 300 s, eternal 900 s. A test that runs below the lower bound of its timeout should take a
smaller size or timeout. `--test_verbose_timeout_warnings` prints a warning for each such test
(https://bazel.build/versions/8.4.2/reference/test-encyclopedia, https://bazel.build/versions/8.4.2/reference/be/common-definitions,
https://bazel.build/versions/8.4.2/reference/command-line-reference#flag--test_verbose_timeout_warnings).

A test of a `junit5_test` suite takes its size from the suite's `size` key in `build/model.toml`.
Without the key, the size is medium. The suite's `sizes` key maps a class name to its own size, for the classes
that run longer or shorter than the rest. In a suite with `each`, `each.sizes` maps a folder to the size of its target.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="size-fits-ci"></a>`size-fits-ci` | `size = "enormous"` on `//build/probe:undeclared_read_test`, which runs in under a second | The journey names the probe as fitting the smaller 900 s timeout. Then every test of the log must fit | `scripts/durations.sh <CI job log>` |
| <a id="test-size-too-big"></a>`test-size-too-big` | `size = "large"` on `//build/probe:undeclared_read_test`, which runs in about one second | Bazel prints `undeclared_read_test: Test execution time (...) outside of range for LONG tests`. With `size = "small"` first, it prints no warning | `scripts/test-timeouts.sh` |

`size-fits-ci` judges every test of a CI log and runs none. It reads the timeout of each test with
`bazel query 'attr(timeout, ...)'`. A test fails when it timed out, ran above 80% of its timeout, or
ran at or below 80% of the next smaller timeout. Above 80%, a slower runner turns the green into a
`TIMEOUT`. Below the next smaller margin, a hung test runs longer than it needs to before it fails.
With two logs, such as the PR and Full runs of one commit, the journey judges each test on its
longer time. Bazel's lower bound (moderate 30 s, long 300 s, eternal 900 s) sits below 80% of the
next smaller timeout (48 s, 240 s, 720 s), so a test that runs 250 s would fit no size under both
rules. The margin decides, so such a test takes the larger size.

## How to get to it (user POV)

Run `bazel test --nocache_test_results --test_verbose_timeout_warnings <targets>`.

## Driving it with the journey scripts

- Run `bash scripts/durations.sh <log>` on the log of the test step of the latest PR or Full run.
- Run `bash scripts/test-timeouts.sh` for the journey `test-size-too-big`.
- Run `bash scripts/test-timeouts.sh <test target>...` over the tests whose suite changed. Report
  each warning and each `TIMEOUT`.

## Gotchas

- A cached result prints no warning. The script passes `--nocache_test_results`.
- Durations measured with several tests in parallel run longer than alone. A test near a bound
  needs a run with `--local_test_jobs=1` before you change its size.
