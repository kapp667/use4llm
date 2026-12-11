load("@rules_shell//shell:sh_test.bzl", "sh_test")
exports_files(["bazel_test.sh", "steps_check.py"])


# The steps check as a Bazel test. Every input is declared: the check's scripts, the use-home.sh it calls,
# the USE fat jar, the plugin jar, tla2tools.jar and the USE home files.
sh_test(
    name = "steps_test",
    size = "large",
    srcs = ["bazel_test.sh"],
    args = [
        "$(rootpath //use-gui:use_gui_deploy.jar)",
        "$(rootpath //plugins/TlaPlugin:TlaPlugin_deploy.jar)",
        "$(rootpath @tla2tools//jar:file)",
        "$(rootpaths //use-core:home_files)",
    ],
    data = [
        "steps_check.py",
        "//.claude/skills/verify-tla-plugin:use_home_sh",
        "//plugins/TlaPlugin:TlaPlugin_deploy.jar",
        "//use-core:home_files",
        "//use-gui:use_gui_deploy.jar",
        "@tla2tools//jar:file",
    ],
    env = {"STEPS_LIMIT": "20"},
)

# Step B of P13: the steps check split into one USE action and one TLC action per chunk of 20 bodies.
# A chunk's TLC action reads only its USE action's output, tla2tools.jar and the judge, so Bazel's action cache
# skips TLC for a chunk whose generated spec and USE results did not change. No digest store.
CHUNKS = 4

[genrule(
    name = "use_k%d" % k,
    srcs = [
        "bazel_chunk.sh",
        "steps_check.py",
        "//.claude/skills/verify-tla-plugin:use_home_sh",
        "//plugins/TlaPlugin:TlaPlugin_deploy.jar",
        "//use-core:home_files",
        "//use-gui:use_gui_deploy.jar",
    ],
    outs = ["chunks/K%d.use" % k],
    cmd = ("bash $(location bazel_chunk.sh) use %d $@ $(location //use-gui:use_gui_deploy.jar) " % k +
           "$(location //plugins/TlaPlugin:TlaPlugin_deploy.jar) $(locations //use-core:home_files)"),
    message = "USE stage of chunk %d" % k,
) for k in range(CHUNKS)]

[genrule(
    name = "tlc_k%d" % k,
    srcs = [
        "bazel_chunk.sh",
        "steps_check.py",
        ":use_k%d" % k,
        "@tla2tools//jar:file",
    ],
    outs = ["chunks/K%d.verdict" % k],
    cmd = "bash $(location bazel_chunk.sh) tlc %d $@ $(location @tla2tools//jar:file) $(location :use_k%d)" % (k, k),
    message = "TLC stage of chunk %d" % k,
) for k in range(CHUNKS)]

sh_test(
    name = "steps_chunks_test",
    srcs = ["bazel_chunk.sh"],
    args = ["gather"] + ["$(rootpath :tlc_k%d)" % k for k in range(CHUNKS)],
    data = ["steps_check.py"] + [":tlc_k%d" % k for k in range(CHUNKS)],
)
