# A change to one module reruns only its dependents

Bazel reruns an action or a test when one of its declared inputs changes. Fine-grained targets keep
that set small (https://bazel.build/versions/8.4.2/configure/best-practices). `bazel query 'rdeps(//..., <target>)'` lists the
targets that a change to `<target>` reaches (https://bazel.build/versions/8.4.2/query/language). The module graph of
`build/model.toml` puts `use-core` below every plugin, so a plugin change must reach no target of
`//use-core`.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="granularity-upward-edge"></a>`granularity-upward-edge` | A `filegroup` named `planted_edge` in `use-core/BUILD.bazel` lists `//plugins/TlaPlugin:TlaPlugin` | The query `//use-core/... intersect rdeps(//..., //plugins/TlaPlugin:TlaPlugin)` prints `//use-core:planted_edge`. The clean tree prints nothing first | `scripts/granularity.sh` |

## How to get to it (user POV)

Run `bazel query 'tests(rdeps(//..., //plugins/TlaPlugin:TlaPlugin))'` to see which tests a plugin change reruns.

## Driving it with the journey scripts

Run `bash scripts/granularity.sh`. The journey uses `bazel query` only and builds nothing. It
also prints the tests outside `//plugins/TlaPlugin` that a plugin change reruns.

## Gotchas

- `//use-assembly:use_home` holds every plugin jar. Every test that reads `use_home` reruns on a
  change to any plugin, such as `//plugins/ModelValidator/oracle:unit_BoundsTest` and
  `//use-gui:it_ShellIT` on a change to the TLA+ plugin. The journey lists them and does not fail
  on them. Report the list.
- `bazel query` works on targets, not actions. The 14 `//prototypes/use-to-tla/ci:chunk_*` tests are
  in the list, but their TLC action does not take the plugin jar as an input. A plugin change that
  leaves the generated specs alone reruns no TLC action. Row `u5-reruns.patch` of
  `build/faults/faults.tsv` proves that in CI.
- `bazel query` does not check visibility, so the planted edge needs no `visibility` change.
