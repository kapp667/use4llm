"""junit5_test: one JUnit 5 test class, run by the JUnit Platform console launcher.

Hand-written. The generator calls it once per test class of each module (`//tools/buildgen`)."""

load("@rules_java//java:defs.bzl", "java_test")

def _escape(value):
    # A `$` in jvm_flags and env is a make variable unless doubled. `$$TEST_TMPDIR` reaches the shell.
    return value.replace("$", "$$")

def junit5_test(name, test_lib, test_class, console, tags, sysprops = {}, jvm_flags = [], env = {}, inputs = []):
    """One test class. `sysprops` become -D flags, `env` the test environment, `inputs` its data."""
    java_test(
        name = name,
        args = ["--select-class", test_class, "--fail-if-no-tests", "--disable-banner"],
        data = inputs,
        env = {k: _escape(v) for k, v in env.items()},
        jvm_flags = ["-D%s=%s" % (k, _escape(v)) for k, v in sorted(sysprops.items())] + [_escape(f) for f in jvm_flags],
        main_class = "org.junit.platform.console.ConsoleLauncher",
        test_class = test_class,
        runtime_deps = [test_lib, console],
        tags = tags,
    )
