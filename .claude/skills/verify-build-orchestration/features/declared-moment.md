# A check that ignores the diff runs at a declared moment, with a reason

Bazel never caches a test tagged `external`, so the test runs on every push whatever the diff
(https://bazel.build/versions/8.4.2/reference/be/common-definitions#common.tags). A target that a
workflow starts with `bazel run` is not a test, so Bazel caches no result for it either. Each such
check must be the `carrier` of a `[[gate]]` row of `build/model.toml` with a `decision`. The row
says when the check runs and why. `//ci:gate_levels` already reads these rows.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="uncached-declared"></a>`uncached-declared` | Tag `external` added to `//ci:role_split_test` | The journey names `//ci:role_split_test (tag external)`. Then the clean tree must name no check | `scripts/test-tags.sh declared` |

## How to get to it (user POV)

Run `bazel query 'attr(tags, "\bexternal\b", tests(//...))'`, and read the `bazel run` steps of `.github/workflows/`.

## Driving it with the journey scripts

Run `bash scripts/test-tags.sh declared`. It runs `bazel query` and reads the workflows.

## Gotchas

- `//ci:gate_levels` requires a `[[gate]]` row only for a level other than `pr`. This journey
  requires a row for a `gate-pr` test tagged `external` too.
