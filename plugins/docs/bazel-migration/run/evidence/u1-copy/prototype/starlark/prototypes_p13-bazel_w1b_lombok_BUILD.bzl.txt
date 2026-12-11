load("@rules_java//java:defs.bzl", "java_library")

# Fault 3: a target that calls a Lombok-generated getter of use-gui. It builds only under
# variant A, --java_header_compilation=false, so it is kept out of //... with "manual".
java_library(
    name = "lombok_caller",
    srcs = ["LombokCaller.java"],
    tags = ["manual"],
    deps = ["//use-gui:use_gui_lib"],
)

GUI_DEPS = [
        "//use-core:use_core",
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
    ]

# Variant B: delombok use-gui into plain sources, so Turbine sees every Lombok member and header
# compilation stays on for the whole graph.
genrule(
    name = "use_gui_delombok",
    srcs = ["//use-gui:module_srcs"] + GUI_DEPS,
    outs = ["use_gui_delombok.srcjar"],
    cmd = """
set -e
root=$$PWD
jdk=$$root/$(JAVABASE)/bin
t=$$root/$(@D)/delombok_work
mkdir -p $$t/out
# Without module-info.java, delombok resolves on the class path, as the Bazel library compiles.
cp -r use-gui/src/main/java $$t/in
rm $$t/in/module-info.java
cp=$$(for f in $(SRCS); do case $$f in *.jar) printf %s: $$root/$$f;; esac; done)
$$jdk/java -jar $(location @use_maven//:org_projectlombok_lombok) delombok --nocopy -f pretty -c $$cp -d $$t/out $$t/in >$$t/log 2>&1 || { head -20 $$t/log; exit 1; }
grep -c . $$t/log >&2 || true
head -5 $$t/log >&2
(cd $$t/out && find . -name '*.java' | LC_ALL=C sort > ../files && $$jdk/jar --create --file $$root/$@ @../files)
""",
    toolchains = ["@bazel_tools//tools/jdk:current_java_runtime"],
    tools = [
        "@bazel_tools//tools/jdk:current_java_runtime",
        "@use_maven//:org_projectlombok_lombok",
    ],
)

java_library(
    name = "use_gui_delomboked",
    srcs = [":use_gui_delombok"],
    javacopts = ["-nowarn"],
    deps = ["@use_maven//:org_projectlombok_lombok"] + GUI_DEPS,
)

java_library(
    name = "lombok_caller_delomboked",
    srcs = ["LombokCaller.java"],
    deps = [":use_gui_delomboked"],
)
