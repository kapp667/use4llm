# Writes stay inside the build's output

Status: not checked at the U1 head. U6 restores it.

The promise is that a build writes nothing into the source tree. Under Bazel, every output goes
under the output base. The check is that `git status --porcelain` is empty after a full build and
test run.

Under Maven, `ci/check-build-writes.sh` and the use-core part of the old incremental script
checked that every write went under the Maven output folder. U1 removed Maven and the `light` job that ran
that script. The `writes-outside` step of U6 checks the promise under Bazel. Until then, nothing in
CI checks the promise, and this skill has no journey for it.
