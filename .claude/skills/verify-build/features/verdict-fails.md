# A failing check fails verdict

A failing test or check in any module fails the `maven` job. The `verdict` job then fails,
and the pull request cannot merge.

## Sub-features

- `verdict-maven`: a failing Surefire or Failsafe test fails the `maven` job.
- `verdict-needs`: `verdict` fails when a job it needs failed, or was cancelled with no newer commit.

## How to get to it (user POV)

- Open a pull request to `TLA+` and read the `verdict` check.

## Driving it with CI

Preconditions: none. Do not drive this promise by hand.

- **Planted fault.** Probe PR #91 planted a failing assertion in `StringUtilTest`. The `maven` job
  failed on `testNthIndexOf expected:<-2> but was:<-1>`, in run 48637821466 of P12.1.
- **Proof of the verdict.** Run 48650440417 of P12.4 shows `verdict` reading the results of the
  jobs it needs.

## Gotchas

- `verdict` has `if: always()`, so it runs and judges even when a job it needs failed or was cancelled.
