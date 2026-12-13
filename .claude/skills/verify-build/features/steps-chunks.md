# The steps check runs in cached chunks

The steps check of the TLA+ plugin, `.claude/skills/verify-tla-plugin-steps/steps_check.py`, judges 279 bodies. `build/chunks.tsv` cuts them into 14 ranges of at most 20 bodies, `K0` to `K13`. The generator writes one `tlc_chunk` per row into `prototypes/use-to-tla/ci/BUILD.bazel`. Each `chunk_<k>` is a `gate-pr` test with two actions. `UseChunk` runs the USE shell with the plugin and writes the specs. `TlcChunk` runs TLC on those specs. The key of `TlcChunk` holds the specs, the USE results, the judge, the TLC jar and the JDK. It holds no plugin jar. A plugin change that leaves the generated spec alone reruns `UseChunk` and takes `TlcChunk` from the cache. `chunk_coverage_test` fails unless the ranges cover each body once.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="body-dropped"></a>`body-dropped` | `K0	0-19` becomes `K0	0-18` in `build/chunks.tsv`, and the generator regenerates the files | `bazel test --config=ci //prototypes/use-to-tla/ci:chunk_coverage_test` exits 3 with `bodies: 279`, `missing 1 (19..19)` and `FAIL: the chunks do not cover each body once`. The clean tree passes first | A6 | `scripts/steps-chunk-body-dropped.sh` |
| <a id="body-repeated"></a>`body-repeated` | `K1	20-39` becomes `K1	19-39`, and the generator regenerates the files | The test exits 3 with `repeated 1` and `FAIL: the chunks do not cover each body once` | A7 | `scripts/steps-chunk-body-repeated.sh` |
| <a id="chunks-not-regenerated"></a>`chunks-not-regenerated` | `K3	60-79` becomes `K3	60-78` and the generated files stay unchanged | `bazel run //tools/buildgen -- check` exits 1 with `buildgen check: stale: prototypes/use-to-tla/ci/BUILD.bazel`. The clean tree passes first | A3 | `scripts/steps-chunks-not-regenerated.sh` |
| <a id="rerun-after-plugin-change"></a>`rerun-after-plugin-change` | First the journey adds a public method to `Reporter.java` of the plugin. That changes the plugin jar and no generated spec. Then it gives the `TlcChunk` action of `build/rules/tlc.bzl` the tool `//use-assembly:use_home` and adds the same method | With the clean rule, `chunk_0` passes and `--explain` names `UseChunk` and no `TlcChunk`. With the planted tool, the check prints `TlcChunk reran after a plugin-only change` and exits 1 | A11, A12 | `scripts/steps-tlc-reruns-on-plugin-change.sh` |
| <a id="broken-step-semantics"></a>`broken-step-semantics` | `if (!rest.isEmpty()) {` becomes `if (false) {` in `Emitter.java`, which drops the `UNCHANGED` clause of a generated step | `chunk_0` exits 3 with a `FAIL` line that names a body `op<i> [...]`, and the log has no `PASS 240 cases`. The clean tree passes first | A13 | `scripts/steps-broken-step-semantics.sh` |

The plant of `broken-step-semantics` is the default variant of `.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh`. It does not depend on an `if` body, because `chunk_0` holds none.

## Not driven by a journey

- The CI run of `bazel test --config=ci --test_tag_filters=gate-pr,-host //...` asserts the ranges themselves (A1), the clean passes of `chunk_0` and of the other 13 chunks (A8, A9), and the inputs of the two actions (A10).
- `//tools/buildgen:refusal_test` asserts the generator refusals for a bad `chunks.tsv` (A4).
- The skills IT no longer runs the steps skill (A14), and no CI path names the store (A15). Both claims are checked by reading the tree.
- The nightly run of every chunk without a cache is not part of the build yet. `--nocache_test_results` does not rerun `TlcChunk`, because `TlcChunk` is a build action. U6 probes `--noremote_accept_cached` against the disk cache.

## How to get to it (user POV)

Run `bazel test --config=ci --test_output=all //prototypes/use-to-tla/ci:chunk_0` for one chunk. Run `bazel test --config=ci //prototypes/use-to-tla/ci:chunk_coverage_test` for the coverage of the ranges. Run `bazel run //tools/buildgen -- check` after you edit `build/chunks.tsv`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0. `rerun-after-plugin-change` and `broken-step-semantics` run `chunk_0` under the CI `PATH`. The measured times of the journeys are in `SKILL.md`, under "Shown to fail".
