"""junit5_test: one test class, run by the JUnit Platform runner of its module's resolution (build/junit).

Hand-written. The generator calls it once per test class of each module (`//tools/buildgen`).
"""

load("@rules_java//java:defs.bzl", "java_binary", "java_test")
load("@rules_shell//shell:sh_test.bzl", "sh_test")

def _escape(value):
    # A `$` in jvm_flags and env is a make variable unless doubled. `$$TEST_TMPDIR` reaches the shell.
    return value.replace("$", "$$")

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
        writable_workdir = False):
    """One test class. `sysprops` become -D flags, `env` the test environment, `inputs` its data.

    `allowed_skips` lists the `<class>#<method>` names of skipped tests that may pass. `workdir` is a folder
    of the runfiles, the working folder of the test. With `writable_workdir` the test runs in a copy of that
    folder under $TEST_TMPDIR, so that it may write next to its inputs."""
    if not console:
        fail("junit5_test %s: its resolution has no JUnit console launcher, so no runner" % name)
    runner = "//build/junit:runner_" + console.split("//")[0].lstrip("@")
    flags = ["-D%s=%s" % (k, _escape(v)) for k, v in sorted(sysprops.items())]
    flags.append("-Djunit.allowed_skips=" + ",".join(allowed_skips))
    flags += [_escape(f) for f in jvm_flags]
    if workdir == None and not writable_workdir:
        java_test(
            name = name,
            args = [test_class],
            data = inputs,
            env = {k: _escape(v) for k, v in env.items()},
            jvm_flags = flags,
            main_class = "build.junit.Runner",
            test_class = test_class,
            runtime_deps = [test_lib, console, runner] + runtime_deps,
            tags = tags,
        )
        return
    java_binary(
        name = name + "_bin",
        jvm_flags = flags,
        main_class = "build.junit.Runner",
        runtime_deps = [test_lib, console, runner] + runtime_deps,
        testonly = True,
    )
    sh_test(
        name = name,
        srcs = ["//build/junit:in_workdir.sh"],
        args = [
            workdir or "",
            "writable" if writable_workdir else "fixed",
            "$(rootpath :%s_bin)" % name,
            test_class,
        ],
        data = inputs + [":" + name + "_bin"],
        env = {k: _escape(v) for k, v in env.items()},
        tags = tags,
    )
