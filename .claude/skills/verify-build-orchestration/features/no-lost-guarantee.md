# No check that CI ran before is lost

A change to the build keeps every defect that CI caught at the base commit. Each planted fault of
`build/faults/faults.tsv` at the base is still a row. Each test of the base is still a test, or each
of its own source files is still a source of a test. The sources of a test are the `srcs` of the
test and of its `<name>_bin` target, which holds the classes of a `junit5_test`. A test split into
several targets keeps its sources, so a split passes.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="no-lost-guarantee"></a>`no-lost-guarantee` | `//ci:role_split_test` deleted from `ci/BUILD.bazel`, and the first row of `faults.tsv` deleted | The journey names the row and `//ci:test-check-role-split.sh`. Then HEAD must lose nothing | `scripts/no-lost-guarantee.sh [base]` |

## How to get to it (user POV)

Compare `bazel query 'tests(//...)'` and the first column of `build/faults/faults.tsv` at two commits.

## Driving it with the journey scripts

Run `bash scripts/no-lost-guarantee.sh`. The base is the sync commit of the coverage record. To
judge a refactor, give the commit before it as the argument. The journey runs `bazel query` on the
base and on HEAD in the same worktree, and builds nothing.

## Gotchas

- A test that has a file in `data` only, such as `//ci:lint_test` on every script, does not count
  as a test of that file. Only `srcs` count.
- The journey reports a source file that HEAD keeps after it deleted the file's test. When a test
  is retired on purpose, say so in the commit message and pass that commit as the next base.
