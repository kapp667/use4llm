# Every test has one gate level

The promise is that each test carries exactly one `gate-*` tag, none is tagged `manual`, and a test above the
pull request level has a `[[gate]]` row whose decision is a row of the protocol log. `//ci:gate_levels` reads
`bazel query 'tests(//...)' --output=streamed_jsonproto`.

Fault: `//prototypes/use-to-tla/ci:chunk_0` re-tagged `gate-full` with no `[[gate]]` row. `//ci:gate_levels`
exits 1 with a line that names `chunk_0`. The row `u6-gate-full.patch` of `build/faults/faults.tsv` plants it.
