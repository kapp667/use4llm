# The job writes nothing outside Bazel's output tree

The promise is that no step of job `ci` leaves a file in the working tree, in `~/.java` or in `/tmp` (depth 2)
that the job did not have before its first Bazel command. `ci/writes-outside.sh snap` lists those places before
and after the Bazel commands, and `ci/writes-outside.sh diff` fails on each new entry.

Fault: `ci/hygiene.sh` patched to run `touch /tmp/u6-fault`. The diff step exits 1 and prints
`new entry outside Bazel's output tree: /tmp/u6-fault`. The row `u6-tmp-write.patch` of
`build/faults/faults.tsv` plants it.
