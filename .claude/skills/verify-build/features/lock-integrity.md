# The dependency locks cannot drift in silence

The Maven artifacts come from the `rules_jvm_external` locks `build/m2_*_install.json`. The Bazel
modules come from `MODULE.bazel.lock`. A lock edited by hand fails the build. So does a lock that
lost an artifact, or a lock left stale after a `MODULE.bazel` change.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="coordinate-removed"></a>`coordinate-removed` | One artifact entry deleted from the first lock | `//build:lock_complete_test` fails with `MISSING ...: absent from the lock` | C12 | `scripts/lock-coordinate-removed.sh` |
| <a id="file-url"></a>`file-url` | The lock's repositories replaced by a `file://` URL | `//build:lock_complete_test` fails with `no https repository lists` | C12 | `scripts/lock-file-url.sh` |
| <a id="version-edited"></a>`version-edited` | The first `"version"` of the lock edited by hand | `bazel build --config=ci //use-core:use-core` fails with `contains an invalid signature` | C11 | `scripts/lock-version-edited.sh` |
| <a id="stale-module-lock"></a>`stale-module-lock` | A `bazel_dep` version changed in `MODULE.bazel`, then the toolchain's `python_version` changed | The first fault makes the build exit 48 under `--lockfile_mode=error`. The second passes that flag, and `buildgen check` names `stale: MODULE.bazel` | C10 | `scripts/lock-stale-module-lock.sh` |

## How to get to it (user POV)

Run `bazel test --config=ci //build:lock_complete_test`, or build any target that needs a Maven
artifact with `--config=ci`.

## Proof

The journey prints `PASS: <name>` and exits 0.
