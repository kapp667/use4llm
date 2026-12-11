# Check 2: a Java toolchain that runs plain javac (VanillaJavaBuilder, no bundled Error Prone),
# so that a target can load Error Prone 2.41.0 itself through -Xplugin, as Maven does.
load("@rules_java//java:defs.bzl", "java_plugin")
load(
    "@rules_java//toolchains:default_java_toolchain.bzl",
    "BASE_JDK9_JVM_OPTS",
    "VANILLA_TOOLCHAIN_CONFIGURATION",
    "default_java_toolchain",
)

package(default_visibility = ["//visibility:public"])

default_java_toolchain(
    name = "vanilla21",
    configuration = VANILLA_TOOLCHAIN_CONFIGURATION,
    # The javac exports of .mvn/jvm.config, which Error Prone needs at run time.
    jvm_opts = BASE_JDK9_JVM_OPTS,
    # VANILLA_TOOLCHAIN_CONFIGURATION leaves java_runtime unset, and analysis then fails with a
    # NullPointerException. The host runtime is the local JDK 21 (.bazelrc).
    java_runtime = "@bazel_tools//tools/jdk:current_host_java_runtime",
    misc = ["-g"],
    source_version = "21",
    target_version = "21",
)

# Error Prone 2.41.0 and the EISOP dataflow of plugins/TlaPlugin/pom.xml, on the processor path.
# No processor_class: javac finds the plugin through -Xplugin:ErrorProne.
java_plugin(
    name = "errorprone_2_41",
    deps = [
        "@w1b_ep//:com_google_errorprone_error_prone_core",
        "@w1b_ep//:io_github_eisop_dataflow_errorprone",
    ],
)
