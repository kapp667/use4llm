# The build keeps JPMS descriptors

A module with `jpms = true` in `build/model.toml` keeps its `module-info.java`. Building
`//<module>:<module>` compiles the descriptor and the module's sources on the module path, as the
Maven build did. The jar holds `module-info.class` at its root.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="exports-removed"></a>`exports-removed` | `exports org.tzi.use.uml.sys;` deleted from `use-core/src/main/java/module-info.java` | `bazel build --config=ci //use-gui:use-gui` exits 1 with `AllLayoutTypes.java:13: error: package org.tzi.use.uml.sys is not visible`. Maven fails at the same file and line | B4 | `scripts/jpms-exports-removed.sh` |
| <a id="requires-unknown"></a>`requires-unknown` | `requires foo.bar;` added to use-core's descriptor | `//use-core:use-core` exits 1 with `module not found: foo.bar` | B5 | `scripts/jpms-requires-unknown.sh` |
| <a id="exports-empty-package"></a>`exports-empty-package` | `exports org.tzi.use.nosuch;` added | `//use-core:use-core` exits 1 with `package is empty or does not exist: org.tzi.use.nosuch` | B5 | `scripts/jpms-exports-empty-package.sh` |
| <a id="module-info-class-at-root"></a>`module-info-class-at-root` | none: `unzip -Z1` on the built jars | `use-core/libuse-core.jar` and `use-gui/libuse-gui.jar` list `module-info.class` at the root | B6 | `scripts/jpms-descriptor-in-jar.sh` |

## How to get to it (user POV)

Run `bazel build --config=ci //use-core:use-core //use-gui:use-gui`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
