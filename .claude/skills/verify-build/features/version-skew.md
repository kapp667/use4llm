# Pinned versions hold

`//<module>:policy` compares the resolved classpaths of the module with the coordinates and versions that `build/model.toml` pins, in both directions. The policy target fails when a coordinate is extra, missing or at another version.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="junit-jupiter-5-11-4"></a>`junit-jupiter-5-11-4` | The `org.junit.jupiter:junit-jupiter` version in `use-core/BUILD.bazel` edited to `5.11.4` | `bazel build --config=ci //use-core:policy` exits 1 and names `org.junit.jupiter:junit-jupiter` and `5.11.4`. The restored tree passes | C8 | `scripts/skew-junit-jupiter.sh` |
| <a id="exclusion-removed"></a>`exclusion-removed` | The `"exclusions" = ["*:*"]` of `use-skill-checks` removed from `build/model.toml`, and the build files regenerated | `//plugins/use-skill-checks:policy` exits 1 and lists the extra coordinates | C9 | none |

The case `exclusion-removed` is not checked at the U2 head. `plugins/use-skill-checks` has no main library, so no policy target exists. A `[[deferred]]` row of `build/model.toml` records the missing target. U3 restores the case. Report it as not checked.

## How to get to it (user POV)

Run `bazel build --config=ci //use-core:policy`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
