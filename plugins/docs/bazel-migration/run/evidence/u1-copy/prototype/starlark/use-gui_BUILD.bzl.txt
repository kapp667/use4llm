# Coarse targets for use-gui: one library and the fat jar that a USE home holds as lib/use-gui.jar.
load("@rules_java//java:defs.bzl", "java_binary", "java_library", "java_plugin")

package(default_visibility = ["//visibility:public"])

java_plugin(
    name = "lombok_plugin",
    # Lombok refuses to run under Turbine (header compilation), so the processor runs in javac only.
    generates_api = False,
    processor_class = "lombok.launch.AnnotationProcessorHider$AnnotationProcessor",
    deps = ["@use_maven//:org_projectlombok_lombok"],
)

java_library(
    name = "use_gui_lib",
    srcs = glob(["src/main/java/**/*.java"], exclude = ["src/main/java/module-info.java"]),
    javacopts = ["-XepDisableAllChecks", "-nowarn"],
    plugins = [":lombok_plugin"],
    resource_strip_prefix = "use-gui/src/main/resources",
    resources = glob(["src/main/resources/**"]),
    deps = [
        "//use-core:use_core",
        "@use_maven//:org_projectlombok_lombok",
        "@use_maven//:com_google_guava_guava",
        "@use_maven//:org_eclipse_jdt_org_eclipse_jdt_annotation",
        "@use_maven//:org_openjfx_javafx_base_linux",
        "@use_maven//:org_openjfx_javafx_graphics_linux",
        "@use_maven//:org_openjfx_javafx_controls_linux",
        "@use_maven//:org_openjfx_javafx_fxml_linux",
        "@use_maven//:org_openjfx_javafx_web_linux",
        "@use_maven//:org_openjfx_javafx_media_linux",
        "@use_maven//:org_openjfx_javafx_swing_linux",
        "@use_maven//:com_itextpdf_itextpdf",
        "@use_maven//:xerces_xercesImpl",
        "@use_maven//:com_ximpleware_vtd_xml",
        "@use_maven//:jline_jline",
        "@use_maven//:org_antlr_antlr_runtime",
    ],
)

# use-gui.jar: jar-with-dependencies in use-gui/pom.xml, here the deploy jar.
java_binary(
    name = "use_gui",
    deploy_manifest_lines = ["Class-Path: ../lib/"],
    main_class = "org.tzi.use.main.gui.Main",
    runtime_deps = [":use_gui_lib"],
)
