# Every CI action outside Bazel is listed

The promise is that `ci/outside-bazel.tsv` names every `run:` command of `pr.yml` job `ci` and `full.yml`
job `full` that does not start with `bazel `, with its reason and a measured time. A new command outside
Bazel fails `//ci:workflow_shape_test`.

Fault: a new step `run: python3 ci/foo.py` in `pr.yml`. The test fails with
`pr.yml: job ci: step '<name>' runs 'python3 ci/foo.py', not in ci/outside-bazel.tsv`.
Command: `bazel test --config=ci //ci:workflow_shape_test`. The row `u6-python3-ci-foo-py.patch` of
`build/faults/faults.tsv` plants it.
