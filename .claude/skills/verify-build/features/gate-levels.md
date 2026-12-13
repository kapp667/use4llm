# Every test has one gate level

The promise is that each test carries exactly one `gate-*` tag, none is tagged `manual`, and a test above the pull request level has a `[[gate]]` row whose decision is a row of the protocol log. `//ci:gate_levels` reads the output of `bazel query 'tests(//...)' --output=streamed_jsonproto`. A test cannot run that query, so the workflow runs it first and passes the dump.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="gate-full-no-row"></a>`gate-full-no-row` | `//prototypes/use-to-tla/ci:chunk_0` is re-tagged `gate-full` and no `[[gate]]` row names it | `bazel run --config=ci //ci:gate_levels -- <dump>` exits 1 with a line that names `chunk_0`. The clean tree passes first | A24, F1 | `scripts/gate-full-without-row.sh` |

The row `u6-gate-full.patch` of `build/faults/faults.tsv` plants the same fault in `//build/faults:all`.

## Not driven by a journey

- `//ci:gate_levels_test` runs the binary on fixture dumps for the other refusals, such as two gate tags, a `manual` tag and a row with no decision (A21 to A23).

## How to get to it (user POV)

Run `bazel query --config=ci 'tests(//...)' --output=streamed_jsonproto > tests.json`, then `bazel run --config=ci //ci:gate_levels -- tests.json`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. The measured time is in `SKILL.md`, under "Shown to fail".
