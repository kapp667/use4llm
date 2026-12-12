# Experiment targets only. Never part of CI.
load("@rules_shell//shell:sh_test.bzl", "sh_test")

# Experiment 1a: the steps check with use-home.sh left out of data. steps_check.py calls it by a path
# relative to itself, so the test reads a file it does not declare.
sh_test(
    name = "steps_undeclared_test",
    size = "large",
    srcs = ["//.claude/skills/verify-tla-plugin-steps:bazel_test.sh"],
    args = [
        "$(rootpath //use-gui:use_gui_deploy.jar)",
        "$(rootpath //plugins/TlaPlugin:TlaPlugin_deploy.jar)",
        "$(rootpath @tla2tools//jar:file)",
        "$(rootpaths //use-core:home_files)",
    ],
    data = [
        "//.claude/skills/verify-tla-plugin-steps:steps_check.py",
        "//plugins/TlaPlugin:TlaPlugin_deploy.jar",
        "//use-core:home_files",
        "//use-gui:use_gui_deploy.jar",
        "@tla2tools//jar:file",
    ],
    env = {"STEPS_LIMIT": "20"},
)

# Experiment 1b: a test that reads a source file through an absolute path it receives in ABS_FILE.
sh_test(
    name = "abs_read_test",
    srcs = ["abs_read.sh"],
)

# Step A: what the root of the sandbox holds, and whether `java` starts there.
sh_test(
    name = "java_probe_test",
    srcs = ["java_probe.sh"],
)
