# Coarse targets for use-core: one library of all main sources plus the ANTLR 3 generated parsers.
load("@rules_java//java:defs.bzl", "java_binary", "java_library")

package(default_visibility = ["//visibility:public"])

G = "src/main/resources/grammars/"

# grammar name -> (package path, parts in the order of use-core/pom.xml)
GRAMMARS = {
    "OCL": ("org/tzi/use/parser/ocl", ["ocl/OCL", "base/OCLBase", "base/OCLLexerRules"]),
    "Soil": ("org/tzi/use/parser/soil", ["soil/Soil", "base/SoilBase", "base/OCLBase", "base/OCLLexerRules"]),
    "USE": ("org/tzi/use/parser/use", ["use/USE", "base/USEBase", "base/OCLBase", "base/SoilBase", "base/OCLLexerRules"]),
    "ShellCommand": ("org/tzi/use/parser/shell", ["shell/ShellCommand", "base/ShellCommandBase", "base/OCLBase", "base/SoilBase", "base/OCLLexerRules"]),
    "Generator": ("org/tzi/use/parser/generator", ["generator/Generator", "base/USEBase", "base/OCLBase", "base/SoilBase", "base/OCLLexerRules"]),
    "TestSuite": ("org/tzi/use/parser/testsuite", ["testsuite/TestSuite", "base/OCLBase", "base/ShellCommandBase", "base/SoilBase", "base/OCLLexerRules"]),
}

# Ant's <concat fixlastline="true"> with <fixcrlf eol="lf"/>: each part ends in LF, CR LF becomes LF.
[genrule(
    name = name + "_g",
    srcs = [G + p + ".gpart" for p in parts],
    outs = ["grammars/" + pkg + "/" + name + ".g"],
    cmd = "for f in $(SRCS); do sed 's/\\r$$//' $$f | awk 1; done > $@",
) for name, (pkg, parts) in GRAMMARS.items()]

java_binary(
    name = "antlr3_tool",
    main_class = "org.antlr.Tool",
    runtime_deps = ["@use_maven//:org_antlr_antlr"],
)

genrule(
    name = "antlr_srcjar",
    srcs = [":" + n + "_g" for n in GRAMMARS],
    outs = ["antlr3-generated.srcjar"],
    cmd = """
set -e
root=$$PWD
java=$$root/$(JAVA)
tool=$$root/$(location :antlr3_tool_deploy.jar)
t=$$(mktemp -d)
mkdir -p $$t/out
cd $(RULEDIR)/grammars
$$java -cp $$tool org.antlr.Tool -o $$t/out """ + " ".join([pkg + "/" + n + ".g" for n, (pkg, _) in GRAMMARS.items()]) + """ >$$t/log 2>&1 || { cat $$t/log; exit 1; }
cd $$t/out
find . -name '*.java' | LC_ALL=C sort > ../files
$$root/$(JAVABASE)/bin/jar --create --file $$root/$@ --date=2000-01-01T00:00:02Z @../files
rm -rf $$t
""",
    toolchains = ["@bazel_tools//tools/jdk:current_java_runtime"],
    tools = [
        ":antlr3_tool_deploy.jar",
        "@bazel_tools//tools/jdk:current_java_runtime",
    ],
)

java_library(
    name = "use_core",
    srcs = glob(["src/main/java/**/*.java"], exclude = ["src/main/java/module-info.java"]) + [":antlr_srcjar"],
    javacopts = ["-XepDisableAllChecks", "-nowarn"],
    resource_strip_prefix = "use-core/src/main/resources",
    resources = glob(["src/main/resources/**"]),
    deps = [
        "@use_maven//:com_google_guava_guava",
        "@use_maven//:org_eclipse_jdt_org_eclipse_jdt_annotation",
        "@use_maven//:org_antlr_antlr_runtime",
        "@use_maven//:jline_jline",
        "@use_maven//:com_googlecode_combinatoricslib_combinatoricslib",
        "@use_maven//:org_jruby_jruby_core",
        "@use_maven//:com_ximpleware_vtd_xml",
    ],
)

# The files a USE home holds beside lib/: etc/ and oclextensions/, as use-assembly lays them out.
filegroup(
    name = "home_files",
    srcs = glob([
        "src/main/resources/etc/*",
        "src/main/resources/oclextensions/*",
    ]),
)
