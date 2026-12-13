# A rerun does no work

The promise is that a second build of an unchanged tree runs no action. `ci/noop-build.sh --config=ci` builds `//...` twice and reads the process summary of the second build. It fails with `the no-op build ran actions` when that build ran an action. The workflow runs it after the tests, so the second build also covers their outputs.

Before U6, the U1 CI rerun showed the promise once, and claim D13 recorded it. `ci/noop-build.sh` checks it on every pull request. The row `u6-second-build.patch` of `build/faults/faults.tsv` plants a related fault in `//build/faults:all`.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="stamped-genrule"></a>`stamped-genrule` | A genrule with `stamp = 1` reads `stable-status.txt`, and a `workspace_status_command` prints a new `STABLE_` key at every build | `ci/noop-build.sh` exits 1 with `the no-op build ran actions`. The clean tree builds twice with no action first | B16, F7 | `scripts/rerun-stamped-genrule.sh` |

A genrule with `no-cache` does not work as a plant, because the action cache answers it on the second build (measured).

## How to get to it (user POV)

Run `ci/noop-build.sh --config=ci` from the checkout.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. The measured time is in `SKILL.md`, under "Shown to fail".
