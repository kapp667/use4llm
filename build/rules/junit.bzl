"""junit5_test: one test class, run by the JUnit Platform runner of its module's resolution (build/junit).

Hand-written. The generator calls it once per test class of each module (`//tools/buildgen`).
"""

load("@rules_java//java:defs.bzl", "java_binary")
load("@rules_shell//shell:sh_test.bzl", "sh_test")

def _escape(value):
    # A `$` in jvm_flags and env is a make variable unless doubled. `$$TEST_TMPDIR` reaches the shell.
    return value.replace("$", "$$")

def _sysprop_flag(key, value):
    # The launcher splits jvm_flags at spaces. A value with spaces is quoted, so that it stays one argument (AssemblyChecksIT).
    if " " in value:
        return "-D%s=\"%s\"" % (key, _escape(value))
    return "-D%s=%s" % (key, _escape(value))

def _runfiles_path(path):
    # A file of another repository has a short path that starts with "../", which is its runfiles path from `_main`.
    return path[len("../"):] if path.startswith("../") else path

def _test_tools_impl(ctx):
    # The JDK and the Python interpreter of the build (B2). A suite starts `java` and `python3` by name, so
    # in_workdir.sh puts both folders first on the test's PATH. The file names them as runfiles paths, one per line.
    java = ctx.toolchains["@bazel_tools//tools/jdk:runtime_toolchain_type"].java_runtime
    py = ctx.toolchains["@rules_python//python:toolchain_type"].py3_runtime
    if not py or not py.interpreter:
        fail("%s: the Python toolchain has no interpreter file" % ctx.label)
    out = ctx.actions.declare_file(ctx.label.name + ".txt")
    # Each file of `tools` is a locked download that a check starts by name (jq). Its folder goes on the PATH too.
    extra = [f for t in ctx.attr.tools for f in t.files.to_list()]
    lines = [
        _runfiles_path(java.java_home_runfiles_path) + "/bin",
        _runfiles_path(py.interpreter.short_path).rsplit("/", 1)[0],
    ] + [_runfiles_path(f.short_path).rsplit("/", 1)[0] for f in extra]
    ctx.actions.write(out, "\n".join(lines) + "\n")
    files = depset(extra + [py.interpreter], transitive = [py.files, java.files])
    return [DefaultInfo(files = depset([out]), runfiles = ctx.runfiles(files = [out], transitive_files = files))]

_test_tools = rule(
    implementation = _test_tools_impl,
    attrs = {"tools": attr.label_list(allow_files = True)},
    toolchains = [
        "@bazel_tools//tools/jdk:runtime_toolchain_type",
        "@rules_python//python:toolchain_type",
    ],
)

# The same rule serves the shell checks of //ci and //.claude: build/junit/tool_path.sh reads the file it writes.
test_tools = _test_tools

def junit5_test(
        name,
        test_lib,
        test_class,
        console,
        tags,
        sysprops = {},
        jvm_flags = [],
        env = {},
        inputs = [],
        runtime_deps = [],
        allowed_skips = [],
        workdir = None,
        writable_workdir = False,
        downloads = {},
        size = None):
    """One test class. `sysprops` become -D flags, `env` the test environment, `inputs` its data.

    `allowed_skips` lists the `<class>#<method>` names of skipped tests that may pass. `workdir` is a folder
    of the runfiles, the working folder of the test (B3). With `writable_workdir` the test runs in a copy of that
    folder under $TEST_TMPDIR, so that it may write next to its inputs. `downloads` maps an environment
    variable to a [[download]] name: the variable holds the runfiles path of the downloaded file (C7)."""
    if not console:
        fail("junit5_test %s: its resolution has no JUnit console launcher, so no runner" % name)
    runner = "//build/junit:runner_" + console.split("//")[0].lstrip("@")
    flags = [_sysprop_flag(k, v) for k, v in sorted(sysprops.items())]
    flags.append("-Djunit.allowed_skips=" + ",".join(allowed_skips))
    flags += [_escape(f) for f in jvm_flags]
    # The test runs as a binary of its own, from a sh_test that sets the working folder (B3). The runner and the
    # console launcher are those of the module's resolution (A1, A6).
    run_env = {k: _escape(v) for k, v in env.items()}
    for var, repo in downloads.items():
        run_env[var] = "$(rlocationpath @%s//file)" % repo
    data = inputs + ["@%s//file" % repo for repo in downloads.values()]
    java_binary(
        name = name + "_bin",
        jvm_flags = flags,
        main_class = "build.junit.Runner",
        runtime_deps = [test_lib, console, runner] + runtime_deps,
        testonly = True,
    )
    # O2: a suite names its Bazel size, which sets the timeout of the test (the size of a test is `medium` by default).
    size_kwargs = {"size": size} if size else {}
    _test_tools(name = name + "_tools")
    run_env["JUNIT_TOOLS"] = "$(rlocationpath :%s_tools)" % name
    sh_test(
        name = name,
        srcs = ["//build/junit:in_workdir.sh"],
        args = [
            workdir or "",
            "writable" if writable_workdir else "fixed",
            "$(rlocationpath :%s_bin)" % name,
            test_class,
        ],
        data = data + [":" + name + "_bin", ":" + name + "_tools"],
        env = run_env,
        tags = tags,
        **size_kwargs
    )
