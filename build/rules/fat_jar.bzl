"""fat_jar: the runtime closure of Java targets as one jar that keeps what Maven's jar-with-dependencies keeps.

Hand-written. java_single_jar (rules_java 9.9.0, java/common/rules/java_single_jar.bzl) calls the same singlejar
tool, but it passes neither of two flags that the Maven jar needs:

- `--no_strip_module_info`: singlejar drops `module-info.class` and `META-INF/versions/*/module-info.class`
  by default (Bazel 8.4.2, src/tools/singlejar/output_jar.cc, "Skip module-info.class files").
- `--add_missing_directories`: singlejar writes a directory entry only for the directories that an input jar
  holds; Maven's jar has one for every parent of an entry (output_jar.cc, "Add any missing parent directory entries").

The rest follows java_single_jar: the runtime jars of the deps, the manifest lines, normalized timestamps,
compression kept, no build data (`--exclude_build_data`).
"""

load("@rules_java//java/common:java_info.bzl", "JavaInfo")

def _fat_jar_impl(ctx):
    inputs = depset(transitive = [d[JavaInfo].transitive_runtime_jars for d in ctx.attr.deps])
    args = ctx.actions.args()
    args.add_all("--sources", inputs)
    args.use_param_file("@%s")
    args.set_param_file_format("multiline")
    args.add_all("--deploy_manifest_lines", ctx.attr.deploy_manifest_lines)
    args.add("--output", ctx.outputs.output)
    args.add_all(["--normalize", "--dont_change_compression", "--exclude_build_data", "--multi_release", "--no_strip_module_info", "--add_missing_directories"])
    ctx.actions.run(
        inputs = inputs,
        outputs = [ctx.outputs.output],
        arguments = [args],
        progress_message = "Merging into %s" % ctx.outputs.output.short_path,
        mnemonic = "FatJar",
        executable = ctx.executable._singlejar,
    )
    return [DefaultInfo(files = depset([ctx.outputs.output]))]

fat_jar = rule(
    implementation = _fat_jar_impl,
    attrs = {
        "deps": attr.label_list(providers = [JavaInfo]),
        "deploy_manifest_lines": attr.string_list(),
        "output": attr.output(mandatory = True),
        "_singlejar": attr.label(default = "@rules_java//toolchains:singlejar", cfg = "exec", executable = True),
    },
)
