# Zero cases fail

A test target that runs zero test cases fails, so an empty suite never passes in silence.

Under Maven, `verdict` read the Surefire and Failsafe reports. It failed on a module with
`*IT.java` classes and no report, and on reports that counted zero tests. U1 removed Maven and its
reports. U3 carries the promise in two places.

- `junit5_test` fails a target whose class holds no test with `junit5_test: no test found in
  <class>`. The case [empty-test-class](tests.md#empty-test-class) drives it.
- `bazel run //tools/buildgen` refuses a module that has a tracked `*IT.java` class that no suite
  selects. The case [it-class-left-out](tests.md#it-class-left-out) drives it.

`ci/check-surefire-reports.py` and `ci/check-failsafe-reports.sh` are deleted. This file has no
journey of its own.
