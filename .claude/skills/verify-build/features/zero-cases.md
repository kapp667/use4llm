# Zero cases fail

A module that has integration tests, or declares Failsafe, must run at least one test. Maven
reports nothing when Failsafe runs zero tests, so `verdict` checks the reports.

## Sub-features

- `zero-report`: a module with `*IT.java` classes and no `TEST-*.xml` report fails.
- `zero-count`: reports that count zero tests fail.

## How to get to it (user POV)

- Read the step `Check that each module with integration tests ran them` of the `verdict` job.

## Driving it with CI

Preconditions: none. Do not drive this promise by hand.

- **Planted fault.** `ci/test-check-inputs.sh` gives `ci/check-failsafe-reports.sh` a module that
  declares Failsafe and has no report. It expects the refusal that names the module. It runs in the
  `light` job.
- **Live proof.** In run 48650440417 of P12.4 the check counted 1 integration test in use-core and
  269 in use-gui.

## Gotchas

- The check reads the reactor from `maven.log`. A log with no reactor list fails the check.
