# Every test has one gate-level tag, and CI selects by tag

`tags` on a test are free text that `--test_tag_filters` selects on
(https://bazel.build/versions/8.4.2/reference/be/common-definitions, https://bazel.build/versions/8.4.2/reference/command-line-reference#flag--test_tag_filters).
`//ci:gate_levels` reads `bazel query 'tests(//...)' --output=streamed_jsonproto` and refuses a test
with no `gate-*` tag, with two, with `manual`, or above `gate-pr` with no `[[gate]]` row.

## Sub-features

| Anchor | Fault | Expected | Proof |
| --- | --- | --- | --- |
| <a id="gate-full-no-row"></a>`gate-full-no-row` | `//prototypes/use-to-tla/ci:chunk_0` re-tagged `gate-full` with no `[[gate]]` row | `//ci:gate_levels` exits 1 and names `chunk_0` | Row `u6-gate-full.patch`, run by `full.yml` |
| <a id="tag-filter-removed"></a>`tag-filter-removed` | The tag filter removed from `full.yml` | `//ci:workflow_shape_test` fails with `selects no allowed tag filter` | Row `u6-tag-filter.patch`, run by `full.yml` |

## How to get to it (user POV)

Run `bazel query 'tests(//...)' --output=streamed_jsonproto > tests.json`, then `bazel run //ci:gate_levels -- tests.json`.

## Driving it with the journey scripts

Do not drive it. `pr.yml` runs `//ci:gate_levels` on every pull request, and `//ci:gate_levels_test` covers the other refusals.

## Gotchas

- A test cannot run `bazel query`, so the workflow writes the dump first and passes it to the binary.
