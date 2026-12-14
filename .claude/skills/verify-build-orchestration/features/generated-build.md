# The build definition is generated, and a hand edit is refused

`//tools/buildgen` writes every generated `BUILD.bazel` and `MODULE.bazel` from `build/model.toml`.
`bazel run //tools/buildgen -- check` reads `HEAD` through `git archive` and prints
`buildgen check: <rule>: <path>` for each finding. `bazel run` builds the target and runs it from
the workspace (https://bazel.build/versions/8.4.2/docs/user-manual).

## Sub-features

| Anchor | Fault | Expected | Proof |
| --- | --- | --- | --- |
| <a id="edited-by-hand"></a>`edited-by-hand` | A line added to `use-core/BUILD.bazel` | `check` exits 1 with `buildgen check: stale: use-core/BUILD.bazel` | Row `u1-edited-by-hand.patch`, run by `full.yml` |

## How to get to it (user POV)

Run `bazel run //tools/buildgen -- check` from a clean checkout.

## Driving it with the journey scripts

Do not drive it. `pr.yml` runs `check` first on every pull request.

## Gotchas

- `check` reads `HEAD`, so a fault must be committed before `check` sees it.
