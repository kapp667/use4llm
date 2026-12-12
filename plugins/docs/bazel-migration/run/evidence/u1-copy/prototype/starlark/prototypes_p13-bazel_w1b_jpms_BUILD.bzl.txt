# Check 1: compile use-core and use-gui as named modules, with module-info.java and --module-path,
# as maven-compiler-plugin does. The Bazel libraries compile on the class path and skip this.

CORE_MP = [
    "@use_maven//:org_antlr_antlr_runtime",
    "@use_maven//:org_eclipse_jdt_org_eclipse_jdt_annotation",
    "@use_maven//:com_google_guava_guava",
    # guava's module-info requires these, which Maven puts on the module path too.
    "@use_maven//:com_google_guava_failureaccess",
    "@use_maven//:org_jspecify_jspecify",
    "@use_maven//:com_google_errorprone_error_prone_annotations",
    "@use_maven//:com_google_j2objc_j2objc_annotations",
    "@use_maven//:com_ximpleware_vtd_xml",
    "@use_maven//:org_jruby_jruby_core",
    "@use_maven//:com_googlecode_combinatoricslib_combinatoricslib",
]

GUI_MP = [
    "@use_maven//:com_itextpdf_itextpdf",
    "@use_maven//:org_openjfx_javafx_base_linux",
    "@use_maven//:org_openjfx_javafx_graphics_linux",
    "@use_maven//:org_openjfx_javafx_controls_linux",
    "@use_maven//:org_openjfx_javafx_fxml_linux",
    "@use_maven//:org_openjfx_javafx_web_linux",
    "@use_maven//:org_openjfx_javafx_media_linux",
    "@use_maven//:org_openjfx_javafx_swing_linux",
    "@use_maven//:org_projectlombok_lombok",
    "@w1b_jpms//:org_kordamp_desktoppanefx_desktoppanefx_core",
    "@w1b_jpms//:org_kordamp_ikonli_ikonli_javafx",
    "@w1b_jpms//:org_kordamp_ikonli_ikonli_core",
    "@w1b_jpms//:org_jetbrains_annotations",
]

genrule(
    name = "jpms_check",
    srcs = [
        "//use-core:module_srcs",
        "//use-core:antlr_srcjar",
        "//use-gui:module_srcs",
    ] + CORE_MP + GUI_MP,
    outs = ["jpms_check.ok"],
    cmd = """
set -e
root=$$PWD
jdk=$$root/$(JAVABASE)/bin
t=$$root/$(@D)/jpms_work
mkdir -p $$t/mp $$t/antlr $$t/core $$t/gui
# One jar per module. The file name gives an automatic module its name, so drop the prefix
# that rules_jvm_external adds (processed_antlr-runtime-3.5.3.jar gives antlr.runtime).
for f in $(SRCS); do case $$f in *.jar) n=$$(basename $$f); n=$${n#processed_}; n=$${n#header_}; [ -e $$t/mp/$$n ] || cp $$f $$t/mp/$$n;; esac; done
(cd $$t/antlr && $$jdk/jar xf $$root/$(location //use-core:antlr_srcjar))
find $$t/antlr -name '*.java' > $$t/core.list
for f in $(locations //use-core:module_srcs); do echo $$root/$$f; done >> $$t/core.list
$$jdk/javac -nowarn -proc:none -encoding UTF-8 --release 21 -d $$t/core --module-path $$t/mp @$$t/core.list > $$t/core.log 2>&1 || { grep -v '^Note:' $$t/core.log | head -40; exit 1; }
for f in $(locations //use-gui:module_srcs); do echo $$root/$$f; done > $$t/gui.list
$$jdk/javac -nowarn -encoding UTF-8 --release 21 -d $$t/gui --module-path $$t/core:$$t/mp \
  --processor-path $$t/mp/lombok-1.18.42.jar @$$t/gui.list > $$t/gui.log 2>&1 || { grep -v '^Note:' $$t/gui.log | head -40; exit 1; }
touch $@
""",
    toolchains = ["@bazel_tools//tools/jdk:current_java_runtime"],
    tools = ["@bazel_tools//tools/jdk:current_java_runtime"],
)
