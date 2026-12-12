# Pinned versions hold

`//<module>:policy` compares the resolved classpaths of the module with the coordinates and versions that `build/model.toml` pins, in both directions. The policy target fails when a coordinate is extra, missing or at another version.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="junit-jupiter-5-11-4"></a>`junit-jupiter-5-11-4` | The `org.junit.jupiter:junit-jupiter` version in `use-core/BUILD.bazel` edited to `5.11.4` | `bazel build --config=ci //use-core:policy` exits 1 and names `org.junit.jupiter:junit-jupiter` and `5.11.4`. The restored tree passes | C8 | `scripts/skew-junit-jupiter.sh` |
| <a id="exclusion-removed"></a>`exclusion-removed` | The `"exclusions" = ["*:*"]` of `use-skill-checks` removed from `build/model.toml`, and the build files regenerated | `bazel build --config=ci //plugins/use-skill-checks:policy` exits 1 with `extra on test classpath:` lines | C9 | `scripts/skew-exclusion-removed.sh` |

The case `exclusion-removed` runs at the U3 head. `plugins/use-skill-checks` has no main library. U3 gives it a `policy` target that compares the test classpath of its test library with `classpath.test`, in both directions. The `*:*` exclusion on the `//use-gui` dependency keeps that module's transitive jars off the classpath. With the exclusion removed, the jars come back, and the target fails with `extra on test classpath:` lines.

## How to get to it (user POV)

Run `bazel build --config=ci //use-core:policy`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
