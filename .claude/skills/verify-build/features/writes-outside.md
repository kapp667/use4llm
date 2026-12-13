# The job writes nothing outside Bazel's output tree

The promise is that no step of job `ci` leaves a file in the working tree, in `~/.java` or in `/tmp` (depth 2) that the job did not have before its first Bazel command. `ci/writes-outside.sh snap` lists those places before and after the Bazel commands, and `ci/writes-outside.sh diff` fails on each new entry.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="tmp-write"></a>`tmp-write` | `ci/hygiene.sh` gets the line `touch /tmp/u6-fault` after its shebang | A snapshot, `bazel run --config=ci //ci:hygiene`, a second snapshot and `ci/writes-outside.sh diff` exit 1 and print `new entry outside Bazel's output tree: /tmp/u6-fault`. The clean tree passes first | B13, F6 | `scripts/writes-hygiene-touch.sh` |

The row `u6-tmp-write.patch` of `build/faults/faults.tsv` plants a similar fault in `//build/faults:all`. The journey removes `/tmp/u6-fault` on exit.

## How to get to it (user POV)

Run `ci/writes-outside.sh snap before.txt`, your Bazel commands, `ci/writes-outside.sh snap after.txt`, then `ci/writes-outside.sh diff before.txt after.txt`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. The measured time is in `SKILL.md`, under "Shown to fail".
