# A change to one module reruns only its dependents

Bazel reruns an action or a test when one of its declared inputs changes. Fine-grained targets keep
that set small (https://bazel.build/versions/8.4.2/configure/best-practices). `bazel query 'rdeps(//..., <target>)'` lists the
targets that a change to `<target>` reaches (https://bazel.build/versions/8.4.2/query/language). The module graph of
`build/model.toml` puts `use-core` below every plugin, so a plugin change must reach no target of
`//use-core`. A test names the USE home that holds the plugins it reads (`use_home_core`, `use_home_mv`,
`use_home_tla` or `use_home` for both), and a skill check names the skill folders it runs. The visibility of each
USE home lists its readers (https://bazel.build/versions/8.4.2/concepts/visibility), so a new reader of a plugin
fails at analysis until its package is added.

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="granularity-upward-edge"></a>`granularity-upward-edge` | A `filegroup` named `planted_edge` in `use-core/BUILD.bazel` lists `//plugins/TlaPlugin:TlaPlugin`. Then a `filegroup` named `planted_home` in `use-gui/BUILD.bazel` lists `//use-assembly:use_home` | The query `//use-core/... intersect rdeps(//..., //plugins/TlaPlugin:TlaPlugin)` prints `//use-core:planted_edge`, and `bazel build --nobuild //use-gui:planted_home` fails with `is not visible`. The clean tree prints nothing first, and its only tests outside `//plugins/TlaPlugin` that read the plugin are the plugin's skills, the steps chunks, the release checks and `//ci:check_inputs_test` | `scripts/granularity.sh` |

## How to get to it (user POV)

Run `bazel query 'tests(rdeps(//..., //plugins/TlaPlugin:TlaPlugin))'` to see which tests a plugin change reruns.

## Driving it with the journey scripts

Run `bash scripts/granularity.sh`. The journey runs `bazel query` and one analysis, and builds nothing.

## Gotchas

- `bazel query` works on targets, not actions. The 14 `//prototypes/use-to-tla/ci:chunk_*` tests read the plugin:
  their USE action runs it to write the specs. Their TLC action does not take the plugin jar as an input. A plugin change that
  leaves the generated specs alone reruns no TLC action. Row `u5-reruns.patch` of
  `build/faults/faults.tsv` proves that in CI.
- `bazel query` does not check visibility, so the planted edge needs no `visibility` change. The planted reader
  needs an analysis, which does.
