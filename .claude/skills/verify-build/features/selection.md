# Selection

A pull request builds only the modules that its changed files reach. `ci/select-checks.sh` turns
the changed files into the `-pl` list of the `maven` job, and Maven adds `-am -amd`.

## Sub-features

- `select-light`: a change to Markdown outside the skill folders runs only `changes` and `light`.
- `select-core`: a change to `use-core` builds every module that depends on it.

## How to get to it (user POV)

- Open a pull request to `TLA+`. The `changes` job of `pr.yml` prints the selection.

## Driving it with CI

Preconditions: none. Do not drive this promise by hand.

- **Planted fault.** `ci/test-select-checks.sh` runs fixed diffs through the selector and fails on
  a wrong selection. It runs in the step `Test the selector` of the `changes` job.
- **Live proof.** Probe PRs #77 (Markdown) and #80 (`use-core`), recorded in the P12.2 Live box of
  `plugins/docs/monorepo-migration-plan.md`.

## Gotchas

- A module that no POM lists never runs. The step `Check that the reactor builds every tracked POM`
  of the `light` job fails on such a module.
