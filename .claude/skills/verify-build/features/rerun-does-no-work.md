# A rerun does no work

Status: not checked at the U1 head. U6 restores it.

The promise is that a second build of an unchanged tree runs no action.

Under Maven, the old incremental script counted compiled classes and ANTLR runs on a rerun. U1
removed Maven. The `noop-build.sh` step of U6 checks the promise under Bazel. Until then, the
promise is shown once, by the U1 CI rerun. The log of that rerun lists `disk cache hit` spawns,
and claim D13 records them. Nothing checks the promise on every pull request, and this skill has
no journey for it.
