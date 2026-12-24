---
name: bazel-reference
description: Routes every Bazel question of the use4llm build to the official documentation at the pinned versions. Read it before you write or review a BUILD file, MODULE.bazel, a lock file, .bazelrc, build/model.toml, the generator //tools/buildgen, a Starlark rule, an aspect, a Bazel CI step, or any design or plan of the Maven to Bazel migration.
---

# Bazel reference

The official documentation decides every Bazel choice of this build. Your memory of Bazel does not.

## What Maven decides and what the documentation decides

The Maven build is the source, not the reference. It says what to keep: the modules, the tests, the artifacts and the checks. The official documentation says how to build them: the orchestration, the target granularity, the declarations, the toolchains, the sandbox, the cache and `.bazelrc`. When the Maven build and the documentation conflict, follow the documentation. Never copy a Maven mechanism when the documentation gives a Bazel practice.

## Procedure

1. Before you write or decide a flag, an attribute, a rule or a toolchain setting, find its row in the topic table below.
2. Read the page. Run `bash .claude/skills/bazel-reference/check.sh read <url>` to print it as text, or open it with WebFetch.
3. When the page and your memory differ, follow the page.
4. Use only the flags and attributes that a page of the pinned version names. Never invent one.
5. When no page answers, read the source at its pin: `bazelbuild/bazel` at `8.4.2`, or the rule set at its pin in the table below. To print a source file, run `bash .claude/skills/bazel-reference/check.sh read <url>` with the file's GitHub `blob` URL at the pinned tag, such as `https://github.com/bazelbuild/bazel/blob/8.4.2/MODULE.bazel`.
6. When neither a page nor the source states the behavior, probe it on the pinned Bazel with `bazel help <command>` or a minimal workspace. Record the probe and its output. Never guess.
7. Record the choice in the commit message, the design table, or the reasons table of `.bazelrc`. Cite the page URL, or the source file URL at the pinned tag and its line number.
8. When you add a URL to this skill, run `bash .claude/skills/bazel-reference/check.sh`. It must print `ALL URLS OK`.

## Pinned versions

`check.sh` reads this table. A URL must use the pin of its row. When a pin moves, change the row and every URL of that tool in the same commit. The Bazel row and the Bazel source row move together.

| Tool | Pin | Docs |
| --- | --- | --- |
| Bazel | `8.4.2` | `https://bazel.build/versions/8.4.2/` |
| Bazel source | `8.4.2` | `bazelbuild/bazel` |
| rules_java | `9.9.0` | `bazelbuild/rules_java` |
| rules_jvm_external | `6.10` | `bazel-contrib/rules_jvm_external` |
| contrib_rules_jvm | `v0.35.0` | `bazel-contrib/rules_jvm` |
| rules_python | `2.2.0` | `bazel-contrib/rules_python` |

The versioned Bazel pages are under `/versions/8.4.2/`. A `/versions/8.4.0/` URL answers 404.

The rules_python row uses 2.2.0. rules_python 2.3.0 and later call `flag_alias` in `MODULE.bazel`, which Bazel 8.4.2 does not define, so 2.5.2 fails to load. See deviation V2 of the U1 spec.

The Java rules ship in rules_java, and Bazel 8.4.2 still documents them on its own pages. The rules_java rows point at source files at the pinned tag for the toolchain and provider details that those pages leave out.

## Topic table

| Question | Pages |
| --- | --- |
| Bzlmod: `MODULE.bazel`, `bazel_dep`, overrides, module extensions, the lock file and `--lockfile_mode` | https://bazel.build/versions/8.4.2/external/overview <br> https://bazel.build/versions/8.4.2/external/module <br> https://bazel.build/versions/8.4.2/external/extension <br> https://bazel.build/versions/8.4.2/external/lockfile <br> https://bazel.build/versions/8.4.2/rules/lib/globals/module |
| Hermeticity and sandboxing: the hermetic Linux sandbox, mount pairs, tmpfs paths, the hermetic `/tmp`, a sandbox inside a container | https://bazel.build/versions/8.4.2/basics/hermeticity <br> https://bazel.build/versions/8.4.2/docs/sandboxing <br> https://bazel.build/versions/8.4.2/reference/command-line-reference |
| Java rules: `java_library`, `java_binary` and its deploy jar, `java_test`, `java_plugin`, `neverlink`, `javacopts` | https://bazel.build/versions/8.4.2/reference/be/java <br> https://bazel.build/versions/8.4.2/docs/bazel-and-java <br> https://bazel.build/versions/8.4.2/rules/lib/toplevel/java_common |
| Java toolchains: `default_java_toolchain`, `java_runtime`, `--java_runtime_version`, `--tool_java_runtime_version`, `package_configuration`, header compilation | https://bazel.build/versions/8.4.2/docs/bazel-and-java <br> https://bazel.build/versions/8.4.2/reference/be/java <br> https://github.com/bazelbuild/rules_java/blob/9.9.0/toolchains/default_java_toolchain.bzl <br> https://github.com/bazelbuild/rules_java/blob/9.9.0/java/common/rules/java_toolchain.bzl |
| Tests: the test environment, `TEST_TMPDIR`, `TEST_UNDECLARED_OUTPUTS_DIR`, exit codes, `--test_output`, `--cache_test_results`, `--flaky_test_attempts` | https://bazel.build/versions/8.4.2/reference/test-encyclopedia <br> https://bazel.build/versions/8.4.2/reference/command-line-reference |
| JUnit 5 suites and Checkstyle: `java_test_suite`, `checkstyle_test` | https://github.com/bazel-contrib/rules_jvm/blob/v0.35.0/README.md |
| Caching: the disk cache and its garbage collection, the repository cache, the remote cache, cache-hit debugging, output directories | https://bazel.build/versions/8.4.2/remote/caching <br> https://bazel.build/versions/8.4.2/remote/cache-local <br> https://bazel.build/versions/8.4.2/remote/output-directories <br> https://bazel.build/versions/8.4.2/reference/command-line-reference |
| Stamping: `--stamp`, `--workspace_status_command` | https://bazel.build/versions/8.4.2/docs/user-manual |
| Queries: `query`, `cquery`, `aquery` and their output formats, such as `jsonproto` | https://bazel.build/versions/8.4.2/query/guide <br> https://bazel.build/versions/8.4.2/query/language <br> https://bazel.build/versions/8.4.2/query/cquery <br> https://bazel.build/versions/8.4.2/query/aquery |
| Starlark rules: providers such as `JavaInfo`, depsets, validation actions, aspects, toolchain resolution, `ctx`, analysis tests | https://bazel.build/versions/8.4.2/extending/rules <br> https://bazel.build/versions/8.4.2/extending/depsets <br> https://bazel.build/versions/8.4.2/extending/aspects <br> https://bazel.build/versions/8.4.2/extending/toolchains <br> https://bazel.build/versions/8.4.2/rules/lib/builtins/ctx <br> https://bazel.build/versions/8.4.2/rules/testing <br> https://github.com/bazelbuild/rules_java/blob/9.9.0/java/private/java_info.bzl |
| rules_jvm_external: `maven.install`, `lock_file`, `exclusions`, `neverlink`, `version_conflict_policy`, `duplicate_version_warning`, `fail_if_repin_required`, `fail_on_missing_checksum`, pinning | https://github.com/bazel-contrib/rules_jvm_external/blob/6.10/README.md <br> https://github.com/bazel-contrib/rules_jvm_external/blob/6.10/docs/bzlmod.md <br> https://github.com/bazel-contrib/rules_jvm_external/blob/6.10/docs/bzlmod-api.md |
| rules_python: hermetic interpreter toolchains, `bootstrap_impl` | https://github.com/bazel-contrib/rules_python/blob/2.2.0/docs/toolchains.md <br> https://github.com/bazel-contrib/rules_python/blob/2.2.0/docs/api/rules_python/python/config_settings/index.md |
| CI: `.bazelrc` configs such as `--config=ci`, flags for scripts, exit codes | https://bazel.build/versions/8.4.2/configure/best-practices <br> https://bazel.build/versions/8.4.2/run/bazelrc <br> https://bazel.build/versions/8.4.2/run/scripts |
| Any other flag: its meaning, default, and whether it is a no-op | https://bazel.build/versions/8.4.2/reference/command-line-reference |

## The JUnit runner

`build/junit/Runner.java` reads `TESTBRIDGE_TEST_ONLY` (`--test_filter`) as a regular expression searched in `class#method`, with `$` added when it holds a `#`, as contrib_rules_jvm's junit5 `PatternFilter` does (https://github.com/bazel-contrib/rules_jvm/blob/v0.35.0/java/src/com/github/bazel_contrib/contrib_rules_jvm/junit5/PatternFilter.java). A filter that matches no case fails the test. rules_java 9.9.0 ships no JUnit runner.

## Mistakes that pass in silence

Each of these mistakes leaves a green build that is wrong. Read the page before you touch the area.

| Mistake | What to check | Page |
| --- | --- | --- |
| An action reads an input it does not declare. The host file is visible in the sandbox, so the action passes here and breaks elsewhere. | Which sandbox runs, and which host paths it mounts | https://bazel.build/versions/8.4.2/docs/sandboxing |
| Inside a container, Bazel falls back from `linux-sandbox` to `processwrapper-sandbox` without an error. | The `--spawn_strategy` list names no weaker strategy | https://bazel.build/versions/8.4.2/docs/sandboxing |
| The cache returns a result built with another version of a host tool, such as a compiler under `/usr`. Bazel does not track tools outside the workspace. | The cache key covers the host image | https://bazel.build/versions/8.4.2/remote/caching |
| A test result comes from the cache, so the test did not run on this change. | `--cache_test_results` in the CI command | https://bazel.build/versions/8.4.2/reference/command-line-reference |
| A failing test passes on a retry. | `--flaky_test_attempts`, and the `flaky` attribute | https://bazel.build/versions/8.4.2/reference/command-line-reference |
| Version resolution moves a `bazel_dep` above its pin. | `--check_direct_dependencies` | https://bazel.build/versions/8.4.2/reference/command-line-reference |
| A stamped build embeds volatile data, so two builds of one commit differ and the cache misses. | Which targets stamp, and which status keys are volatile | https://bazel.build/versions/8.4.2/docs/user-manual |
| A flag that the pinned version accepts but ignores. | The flag's entry says no-op or deprecated. When the entry says nothing, read the flag's definition in the Bazel source, then probe with `bazel help <command>` | https://bazel.build/versions/8.4.2/reference/command-line-reference |
| The build rewrites the lock file, so a resolution change lands without review. | `--lockfile_mode` in CI | https://bazel.build/versions/8.4.2/external/lockfile |
