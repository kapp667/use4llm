# Zero cases fail

Status: not checked at the U1 head. U3 restores it.

The promise is that a test target that runs zero test cases fails, so an empty suite never passes in
silence.

Under Maven, `verdict` read the Surefire and Failsafe reports. It failed on a module with
`*IT.java` classes and no report, and on reports that counted zero tests. U1 removed Maven and its
reports. U3 runs every test suite under Bazel and brings the report checks back. Until then,
nothing in CI checks this promise, and this skill has no journey for it.
