# A failing check fails verdict

Status: no journey. The promise is checked by `//ci:workflow_shape_test` and by the log of a red pull request.

The promise is that any failing check of the `ci` job fails `verdict`, and the pull request cannot
merge. `.github/workflows/pr.yml` has the jobs `ci` and `verdict`, and `verdict` fails unless `ci`
succeeded (claim D10). `//ci:workflow_shape_test` fails unless the jobs are exactly `ci` and `verdict`
and `verdict` has `needs: [ci]`.

No journey plants a failing check to watch `verdict` fail. A planted failing check shows its own
message in the journeys of [the CI checks](ci-checks.md) and of [the workflow shape](outside-bazel.md),
and a red pull request shows the `verdict` status.
