# A rerun does no work, and a cached result equals a clean run

An action reruns only when its inputs, its command, or its environment change. A cached result is
correct only when the action is deterministic and hermetic (https://bazel.build/versions/8.4.2/remote/caching, https://bazel.build/versions/8.4.2/remote/cache-local).
`--nocache_test_results` reruns every test (https://bazel.build/versions/8.4.2/reference/command-line-reference#flag--cache_test_results).

## Sub-features

| Anchor | Fault | Expected | Proof |
| --- | --- | --- | --- |
| <a id="second-build"></a>`second-build` | A second build that runs one action | `ci/noop-build.sh` exits 1 with `the no-op build ran actions` | Row `u6-second-build.patch`, run by `full.yml` |
| <a id="timestamp"></a>`timestamp` | A build timestamp in one zip entry | `ci/reproducible.sh` exits 1 with `differs` | Row `u4-timestamp.patch`, run by `full.yml` |

## How to get to it (user POV)

Run `ci/noop-build.sh --config=ci`, and `ci/reproducible.sh --config=ci` for two cold builds.

## Driving it with the journey scripts

Do not drive it. `pr.yml` runs `ci/noop-build.sh` on every pull request. `full.yml` runs
`ci/reproducible.sh`. Its scheduled run also runs every test with `--nocache_test_results --disk_cache=`,
while a push run takes cached results. A test that passes from the cache and fails clean fails the
scheduled run.

## Gotchas

- `ci/reproducible.sh` compares the release zip and the module jars only. No check compares the
  cached and the clean test results of one commit. The scheduled run gives a clean verdict on the
  latest commit.
