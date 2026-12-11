# Every CI action outside the build is listed

Status: not checked at the U1 head. U6 restores it.

The promise: every CI action that does not run through the build tool is named, with its reason,
in one list. A new action outside that list fails CI.

Under Maven, the `light` job ran `ci/check-outside-maven.py`, which compared the workflows with
`ci/outside-maven.tsv`. U1 removed the `light` job, so no workflow runs that check at the U1 head.
U6 replaces the list with `ci/outside-bazel.tsv` and its check. Until then, nothing in CI checks
the promise, and this skill has no journey for it.
