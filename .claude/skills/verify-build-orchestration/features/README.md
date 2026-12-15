# Build orchestration map

This folder has one file per promise of the build's orchestration. Read the file of a promise
before you drive it or cite it.

## Baseline preconditions

- A committed checkout of the commit under test, with Bazel 8.4.2 through `bazelisk` on `PATH`.
- Network access to the Bazel Central Registry and Maven Central, or a warm repository cache.
- The Linux sandbox. In a container, the container runs with `--privileged`.

## Features

These promises have a journey, because no CI check proves them:

- [A change reruns only the tests that read it, and its verdict waits for no long test](granularity.md). Journeys `rerun-scope`, `wait-per-change` and `granularity-upward-edge`.
- [Each test's size and timeout fit its run time](test-size-timeout.md). Journeys `size-fits-ci` and `test-size-too-big`.
- [A test outside the sandbox is never cached](hermetic-inputs.md#unsandboxed-is-uncached). Journey `unsandboxed-is-uncached`.
- [A check that ignores the diff runs at a declared moment, with a reason](declared-moment.md). Journey `uncached-declared`.
- [No check that CI ran before is lost](no-lost-guarantee.md). Journey `no-lost-guarantee`.
- [--test_filter and shard_count reach the JUnit runner](filter-and-shard.md). Journey `filter-and-shard`. It passes since the fix of issue #210.

Four promises are proved in CI. Their files cite the check and the planted-fault row, and you do not
drive them:

- [An undeclared input fails in the sandbox](hermetic-inputs.md).
- [Every test has one gate-level tag, and CI selects by tag](gate-tags.md).
- [A rerun does no work, and a cached result equals a clean run](cache-correctness.md).
- [The build definition is generated, and a hand edit is refused](generated-build.md).
