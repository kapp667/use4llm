"""R parts of the Maven to Bazel translation: each rule is written once and fed by generated data."""

load("@rules_java//java:defs.bzl", "java_binary")
load("@rules_java//java/common:java_info.bzl", "JavaInfo")
load("@rules_shell//shell:sh_test.bzl", "sh_test")

def antlr3_srcjar(name, grammars, tool):
    """antrun concat (fixcrlf, fixlastline) of each grammar's parts, then ANTLR 3 to one srcjar."""
    gfiles = []
    for path, parts in grammars.items():
        out = name + "_g/" + path
        native.genrule(
            name = name + "_" + path.replace("/", "_").replace(".", "_"),
            srcs = parts,
            outs = [out],
            cmd = "for f in $(SRCS); do sed 's/\\r$$//' $$f | awk 1; done > $@",
        )
        gfiles.append(out)
    java_binary(name = name + "_tool", main_class = "org.antlr.Tool", runtime_deps = [tool])
    native.genrule(
        name = name,
        srcs = gfiles,
        outs = [name + ".srcjar"],
        cmd = """
set -e
root=$$PWD
java=$$root/$(JAVA)
tool=$$root/$(location :%s_tool_deploy.jar)
t=$$(mktemp -d)
mkdir -p $$t/out
cd $(RULEDIR)/%s_g
$$java -cp $$tool org.antlr.Tool -o $$t/out %s >$$t/log 2>&1 || { cat $$t/log; exit 1; }
cd $$t/out
find . -name '*.java' | LC_ALL=C sort > ../files
$$root/$(JAVABASE)/bin/jar --create --file $$root/$@ --date=2000-01-01T00:00:02Z @../files
rm -rf $$t
""" % (name, name, " ".join(grammars.keys())),
        toolchains = ["@bazel_tools//tools/jdk:current_java_runtime"],
        tools = [":%s_tool_deploy.jar" % name, "@bazel_tools//tools/jdk:current_java_runtime"],
    )

def jar_with_main_class(name, lib, main_class, out, visibility = None):
    """maven-jar-plugin with a manifest mainClass: the library jar plus Main-Class."""
    native.genrule(
        name = name,
        srcs = [lib],
        outs = [out],
        visibility = visibility,
        cmd = "cp $(location %s) $@ && chmod u+w $@ && $(JAVABASE)/bin/jar --update --file $@ --main-class %s" % (lib, main_class),
        toolchains = ["@bazel_tools//tools/jdk:current_java_runtime"],
        tools = ["@bazel_tools//tools/jdk:current_java_runtime"],
    )

def _place_impl(ctx):
    outs = []
    for f in ctx.files.srcs:
        if ctx.attr.rename:
            rel = ctx.attr.rename
        else:
            p = f.short_path
            if not p.startswith(ctx.attr.strip + "/"):
                fail("%s is not under %s" % (p, ctx.attr.strip))
            rel = p[len(ctx.attr.strip) + 1:]
        o = ctx.actions.declare_file(ctx.attr.prefix + "/" + rel)
        ctx.actions.symlink(output = o, target_file = f)
        outs.append(o)
    return [DefaultInfo(files = depset(outs), runfiles = ctx.runfiles(files = outs))]

place = rule(
    doc = "dependency:copy and resources:copy-resources: lay files out under prefix/.",
    implementation = _place_impl,
    attrs = {
        "srcs": attr.label_list(allow_files = True),
        "strip": attr.string(),
        "prefix": attr.string(mandatory = True),
        "rename": attr.string(),
    },
)

def _classes_dir_impl(ctx):
    jar = ctx.attr.lib[JavaInfo].runtime_output_jars[0]
    d = ctx.actions.declare_directory(ctx.label.name)
    ctx.actions.run_shell(inputs = [jar], outputs = [d], command = "unzip -q -o %s -d %s" % (jar.path, d.path))
    return [JavaInfo(output_jar = d, compile_jar = None)]

classes_dir = rule(
    doc = "Failsafe classesDirectory: the main classes as a folder, first on the test classpath.",
    implementation = _classes_dir_impl,
    attrs = {"lib": attr.label(providers = [JavaInfo])},
)

def maven_tests(name, workdir, roots, includes, excludes, deps, jvm_flags, data, classes_from = None):
    """One java_test per class that Surefire or Failsafe would select, run by the JUnit Platform."""
    tests = []
    if classes_from:
        classes_dir(name = name + "_classes", lib = classes_from, testonly = True)
        deps = [":" + name + "_classes"] + deps
    for root in roots:
        files = native.glob(
            [root + "/" + i for i in includes],
            exclude = [root + "/" + e for e in excludes] + [root + "/**/*$*"],
            allow_empty = True,
        )
        for f in files:
            cls = f[len(root) + 1:-len(".java")].replace("/", ".")
            t = name + "_" + cls.replace(".", "_")
            java_binary(
                name = t + "_bin",
                testonly = True,
                main_class = "use4llm.bazel.JUnit5Runner",
                jvm_flags = jvm_flags,
                data = data,
                runtime_deps = deps + ["//bazel:junit5_runner"],
            )

            # Surefire and Failsafe run in the module's folder: the test starts there.
            sh_test(
                name = t,
                srcs = ["//bazel:in_dir.sh"],
                args = [workdir, "$(rootpath :%s_bin)" % t, cls],
                data = [":" + t + "_bin"],
                timeout = "long",
            )
            tests.append(":" + t)
    native.test_suite(name = name, tests = tests)
