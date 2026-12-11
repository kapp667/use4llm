# W1a: Gazelle Java targets for use-core on Bazel 8.4.2

## Question

Can the Gazelle Java extension of `contrib_rules_jvm` 0.35.0, with `gazelle` 0.45.0 and `rules_go`
0.53.0, generate per-package targets for use-core on Bazel 8.4.2? If not, which granularity works?

## Verdict

VERIFIED for module granularity. NOT VERIFIED for package granularity.

- Package granularity. Gazelle writes 45 `java_library` targets. The build fails on 19 dependency
  cycles that span 15 targets. The cycles are in the Java sources, so no directive removes them.
- Module granularity, set by `# gazelle:java_module_granularity module`. Gazelle writes one
  `java_library` with all 576 main sources. The six ANTLR srcjars join it through `# keep` entries.
  `bazel build //use-core/...` passes. A second Gazelle run changes no file.

## Setup

The probe changes `MODULE.bazel`, `BUILD.bazel` and `use-core/BUILD.bazel`.

- `bazel_dep` on `contrib_rules_jvm` 0.35.0, `gazelle` 0.45.0 and `rules_go` 0.53.0.
- The root `BUILD.bazel` has a `gazelle` target and a `gazelle_binary` with the Java language only,
  as the README shows. Read at
  https://raw.githubusercontent.com/bazel-contrib/rules_jvm/v0.35.0/java/gazelle/README.md
- Root directives `java_maven_repository_name use_maven` and `java_maven_install_file maven_install.json`.
- `go_sdk.host()` in the root module. The `go_sdk.download(version = "1.23.6")` of
  `contrib_rules_jvm` first reads the version list from `go.dev`, and the network refuses `go.dev`.
  The host has Go 1.24.7. Measured.
- The hand-written `use_core` library is gone. The ANTLR genrules stay, split into one srcjar per
  grammar, such as `:antlr_OCL` and `:antlr_Soil`.
- `use-core/BUILD.bazel` has `gazelle:exclude` for `src/test`, `src/it`,
  `src/main/resources/examples` and `src/main/java/module-info.java`, and
  `java_generate_resources false`.

Every Bazel command ran with an `--output_user_root` of its own and these flags:

	--repository_cache=<shared cache>
	--override_repository=bazel_lib++toolchains+bats_toolchains=<empty repository>
	--override_repository=contrib_rules_jvm++_repo_rules+grpc-java=<patched grpc-java v1.79.0 checkout>

The network refuses GitHub source archives, `github.com/<owner>/<repo>/archive/...`, of
repositories that are not attached to the session. The answer is `403 Forbidden` with the body
"GitHub access to this repository is not enabled for this session". Measured. A `git clone` of the
same tag works, so the grpc-java override is that clone with `third_party/grpc-java.patch` of
`contrib_rules_jvm` applied. `bazel_lib` 3.0.0 registers `@bats_toolchains//:all` in its
`MODULE.bazel` at line 28. Read. Gazelle does not need bats, so an empty repository replaces it.

## Commands

| # | Command | Exit | Evidence |
| --- | --- | --- | --- |
| 1 | `bazel build //:gazelle_bin` without overrides | 1 | `Error downloading [https://github.com/bats-core/bats-core/archive/v1.10.0.tar.gz] ... 403 Forbidden` |
| 2 | same, with the bats override | 1 | `Error downloading [https://github.com/grpc/grpc-java/archive/refs/tags/v1.79.0.tar.gz] ... 403 Forbidden` |
| 3 | same, with both overrides | 1 | `Error downloading [https://go.dev/dl/?mode=json&include=all, https://golang.google.cn/dl/?mode=json&include=all] ... agent proxy: no rule or network setting allows this host` |
| 4 | same, plus `go_sdk.host()` | 0 | `Elapsed time: 1247.579s`, `1120 processes`. Most actions compile protobuf in C++ |
| 5 | `bazel run //:gazelle -- use-core` with no excludes | 1 | parse errors on `src/main/resources/examples/**/*.java`, `Unable to find package for import` for `com.google.common.testing` and `com.tngtech.archunit.junit`, and two candidates for `org.junit.jupiter.api` |
| 6 | same, with the excludes, package granularity | 0 | 45 `java_library`, 1 `java_binary`, 1 `pkg_files` |
| 7 | `bazel build --keep_going //use-core/...` | 1 | `use-core/src/main/resources/BUILD.bazel` loads `@rules_pkg`, which is not a dependency. The new package also breaks the grammar labels of `use-core/BUILD.bazel` |
| 8 | Gazelle with `java_generate_resources false`, then the build | 1 | 19 `cycle in dependency graph` errors over 15 targets, and `module-info.java:2: error: module not found: antlr.runtime` |
| 9 | Gazelle with `java_module_granularity module`, then the build | 1 | `Building use-core/libuse-core.jar (576 source files, 6 source jars) failed` on Error Prone `[InfiniteRecursion]` and `[IdentityBinaryExpression]` |
| 10 | `javacopts = ["-XepDisableAllChecks", "-nowarn"]` added by hand, Gazelle, then the build | 0 | `Build completed successfully` |
| 11 | Gazelle a second time after the commit | 0 | `git status --porcelain` prints 0 lines |
| 12 | `bazel run //:gazelle -- -mode=diff use-core` | 0 | no diff |

Two of the cycles from step 8, as package paths under `org/tzi/use`:

	config, util, config
	uml/sys, util/soil/exceptions, parser/soil/ast, util/soil, uml/sys/soil, uml/sys/statemachines, uml/sys

## What Gazelle could not resolve

- Generated parser classes. Gazelle reports no error, because it resolves an import by its Java
  package. The parser classes are absent from the target until a `# keep` entry adds the srcjar.
  Measured. Package granularity needs one srcjar per grammar package. Module granularity takes all six.
- Cycles. 15 of the 45 package targets are in a cycle. Measured. Module granularity removes them.
- Reflection. The README says that Gazelle does not detect runtime dependencies. Read. use-core's
  main sources contain no `Class.forName`, `loadClass`, `URLClassLoader`, `ServiceLoader` or
  `newInstance(`. Measured with `grep`. Plugin loading is outside use-core, so this probe does not
  test it. Inferred.
- `jline` is in no generated `deps`, and no main source names it. Measured.
- `module-info.java`. Under package granularity, Gazelle gives it a target of its own, and that
  target fails. Under module granularity, the probe excludes it. Measured.
- `javacopts`. Gazelle does not write them, and it keeps a hand-written value. Measured.

## What stays open

- `use-gui` and `plugins/TlaPlugin` still depend on `//use-core:use_core`. Gazelle names the
  target `use-core`. The probe did not build them.
- Tests. `src/test` and `src/it` need guava-testlib and archunit-junit5, which
  `maven_install.json` lacks, and a `gazelle:resolve` for `org.junit.jupiter.api`.
- Resources. With `java_generate_resources true`, Gazelle needs a `rules_pkg` dependency and
  writes a BUILD file in `src/main/resources`. That file conflicts with the grammar sources of the
  genrules.
- Network. The probe used local overrides for two refusals. A real build needs the GitHub archive
  downloads of `grpc/grpc-java` and `bats-core/bats-core`, and either `go.dev` or a pinned `sdks`
  map for the Go SDK.
- Cost. The first build of `//:gazelle_bin` took 1247.6 s, measured once on a cold cache. Bazel
  compiles protobuf from source for it.
- Bazel 7 against Bazel 8. `contrib_rules_jvm` 0.35.0 runs on Bazel 8.4.2 for these steps.
  Measured. The probe did not check which Bazel versions the BCR tests it on.
