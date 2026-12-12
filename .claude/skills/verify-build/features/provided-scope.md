# Provided jars stay off the runtime classpath

A dependency that Maven scopes as `provided` is on the compile classpath, not on the runtime classpath. `//<module>:policy` compares the runtime classpath of the module's main library with `classpath.runtime` of `build/model.toml`. For TlaPlugin, `classpath.runtime` has no entries. Lombok is provided, so it stays off the runtime classpath.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="lombok-on-runtime-classpath"></a>`lombok-on-runtime-classpath` | `@m2_gui//:org_projectlombok_lombok` added to the `deps` of `TlaPlugin` in `plugins/TlaPlugin/BUILD.bazel` | `bazel build --config=ci //plugins/TlaPlugin:policy` exits 1 with `extra on runtime classpath: org.projectlombok:lombok:1.18.42`. The restored tree passes | C7 | `scripts/provided-lombok-runtime.sh` |

## How to get to it (user POV)

Run `bazel build --config=ci //plugins/TlaPlugin:policy`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
