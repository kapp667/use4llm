# A rerun does no work

Status: not checked at the U1 head. U6 restores it.

The promise: a second build of an unchanged tree runs no action.

Under Maven, the old incremental script counted compiled classes and ANTLR runs on a rerun. U1
removed Maven. The `noop-build.sh` step of U6 checks the promise under Bazel. Until then, only the
U1 CI rerun shows it once, as `disk cache hit` spawns in the rerun's log (claim D13). Nothing
checks it on every pull request, and this skill has no journey for it.
