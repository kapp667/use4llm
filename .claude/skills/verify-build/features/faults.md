# Every planted fault is caught, and the release zip is reproducible

The promise is that each row of `build/faults/faults.tsv` fails its command with its text, and that the clean export passes that command. `bazel run --config=ci //build/faults:all` applies each patch to a `git archive` export of HEAD, with its own Bazel output root, and checks the exit status and the regex of the row. `ci/reproducible.sh` builds the release zip from two exports and fails when the zips differ.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="row-passes"></a>`row-passes` | A row is added to `build/faults/faults.tsv` whose `regex` is `NEVER_MATCHES_ZZZ` | `bazel run --config=ci //build/faults:all` exits 1 and names the patch of that row. The clean tree passes first | B21 | `scripts/faults-bad-row.sh` |
| <a id="reproducible"></a>`reproducible` | A rule writes `date +%s%N` to `buildtime.txt` with `no-cache`, and the release layout adds that file | `ci/reproducible.sh` exits 1 and names `use-7.5.0-use-bin.zip`. The clean tree passes first | B19 | `scripts/faults-reproducible-timestamp.sh` |

## Not driven by a journey

- `//ci:faults_table_test` fails when a fault of the plan has no row. It runs in the `gate-pr` set.
- The other rows of `faults.tsv` run in `//build/faults:all` at the `full` level. The journeys cover the runner, not each row.

## How to get to it (user POV)

Run `bazel run --config=ci //build/faults:all`. It takes more than 15 minutes. Run `bash ci/reproducible.sh` for the zip. It builds the zip twice and needs about 5 GB of free disk.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. `faults-reproducible-timestamp` builds the zip four times. The measured times are in `SKILL.md`, under "Shown to fail".
