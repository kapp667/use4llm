# A failing check fails verdict

Status: not checked at the U1 head. U6 restores it.

The promise is that any failing check of the `ci` job fails `verdict`, and the pull request cannot
merge.

At the U1 head, `.github/workflows/pr.yml` has the jobs `ci` and `verdict`, and `verdict` fails
unless `ci` succeeded (claim D10). No test checks that shape yet. U6 adds
`//ci:workflow_shape_test` and `//build/faults:all`, which plant a failing check and expect
`verdict` to fail. Until then, this skill has no journey for it.
