# Every visible planted fault is caught

The promise is that each fault of `build/faults/faults.tsv` fails its command with its text, and that the
clean export passes that command. `bazel run --config=ci //build/faults:all` applies each patch to a `git
archive` export of HEAD, with its own Bazel output root, and checks the exit status and the regex of the row.

Fault: change the `regex` of one row of `build/faults/faults.tsv` so that it matches nothing. The run fails with
`FAIL <patch>: no output line matches '<regex>'` and names the patch. `//ci:faults_table_test` fails when a fault
of the plan has no row.
