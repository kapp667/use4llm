# The TLA+ plugin, one library per package. The package graph is a DAG:
#   core, read, store, tlc -> api ; shell -> api core read store tlc
load("@rules_java//java:defs.bzl", "java_binary", "java_library", "java_test")

package(default_visibility = ["//visibility:public"])

S = "src/main/java/org/tzi/use/tla/"

# The strict flags of plugins/TlaPlugin/pom.xml, on Bazel's own Error Prone.
STRICT = [
    "-Xlint:all",
    "-Werror",
    "-Xep:CheckReturnValue:ERROR",
    "-Xep:UnusedVariable:ERROR",
    "-XepOpt:CheckReturnValue:Packages=org.tzi.use.tla",
]

USE = [
    "//use-core:use_core",
    "//use-gui:use_gui_lib",
]

java_library(
    name = "api",
    srcs = glob([S + "api/*.java"]),
    javacopts = STRICT,
)

[java_library(
    name = p,
    srcs = glob([S + p + "/*.java"]),
    javacopts = STRICT,
    deps = [":api"] + USE,
) for p in ["core", "read", "store", "tlc"]]

java_library(
    name = "shell",
    srcs = glob([S + "shell/*.java"]),
    javacopts = STRICT,
    resource_strip_prefix = "plugins/TlaPlugin",
    resources = ["useplugin.xml"],
    deps = [
        ":api",
        ":core",
        ":read",
        ":store",
        ":tlc",
    ] + USE,
)

# TlaPlugin.jar: the plugin's classes and useplugin.xml. USE and its libraries are left out, as Maven's
# provided scope leaves them out.
java_binary(
    name = "TlaPlugin",
    create_executable = False,
    # USE's plugin runtime loads the class the manifest names.
    deploy_manifest_lines = ["Main-Class: org.tzi.use.tla.shell.TlaPlugin"],
    deploy_env = ["//use-gui:use_gui"],
    main_class = "org.tzi.use.tla.shell.TlaPlugin",
    runtime_deps = [":shell"],
)

T = "src/test/java/org/tzi/use/tla/"

java_library(
    name = "test_support",
    testonly = True,
    srcs = glob([T + "support/*.java"]),
    deps = [
        ":api",
        ":core",
        ":read",
        "@use_maven//:org_junit_jupiter_junit_jupiter_api",
    ] + USE,
)

# JUnit 5 through the console launcher, one test target per package.
[java_test(
    name = p + "_test",
    srcs = glob([T + p + "/*.java"]),
    args = ["--select-package=org.tzi.use.tla." + p, "--fail-if-no-tests", "--disable-banner"],
    main_class = "org.junit.platform.console.ConsoleLauncher",
    resource_strip_prefix = "plugins/TlaPlugin/src/test/resources",
    resources = glob(["src/test/resources/**"]),
    use_testrunner = False,
    # Env reads the handover folder by a path relative to the test's working folder, the runfiles root.
    data = [
        "//p2p/tla-plugin:handover",
        "@tla2tools//jar:file",
    ],
    jvm_flags = [
        "-Dtla.handover=p2p/tla-plugin/handover",
        "-Dtla.tlc.jar=$${PWD}/$(rootpath @tla2tools//jar:file)",
    ],
    deps = [
        ":api",
        ":test_support",
        "@use_maven//:org_junit_jupiter_junit_jupiter_api",
        "@use_maven//:org_junit_jupiter_junit_jupiter_params",
    ] + deps + USE,
    runtime_deps = ["@use_maven//:org_junit_platform_junit_platform_console_standalone"],
) for p, deps in [
    ("store", [":store"]),
    ("core", [":core", ":read"]),
]]
