# Every action outside Maven is listed

Each `run` step of a workflow that is not a Maven build has a row in `ci/outside-maven.tsv`. The
row gives the step's input, its reason to stay out of Maven and its cost under Maven.

## Sub-features

- `outside-unlisted`: an unlisted workflow step fails.
- `outside-stale`: a row that names no step fails.
- `outside-action`: a `uses` action outside the fixed list fails.

## How to get to it (user POV)

- Read the step `Check that every CI action outside Maven is listed` of the `light` job.

## Driving it with CI

Preconditions: none. Do not drive this promise by hand.

- **Planted fault.** `ci/test-check-outside-maven.sh` adds an unlisted workflow step, an unlisted
  `gate.sh` step and a stale row to scratch copies. It expects exit 1 and the name of each. It runs
  in the same step.

## Gotchas

- A new row needs a measured reason, by the owner rule of 2026-12-11. The check proves that the
  row exists, not that its reason holds.
