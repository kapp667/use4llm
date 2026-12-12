"""use_home: the USE home (lib/use-gui.jar, lib/plugins/<jar>, etc/, oclextensions/) as one symlink per file.

Hand-written. A test names a file of the home by its runfiles path (`@runfiles/use-assembly/use_home/...`).
"""

def _use_home_impl(ctx):
    files = []
    seen = {}

    def put(path, src):
        if path in seen:
            fail("use_home: two inputs on %s: %s and %s" % (path, seen[path], src.short_path))
        seen[path] = src.short_path
        out = ctx.actions.declare_file(ctx.label.name + "/" + path)
        ctx.actions.symlink(output = out, target_file = src)
        files.append(out)

    put("lib/use-gui.jar", ctx.file.gui)
    # The core jar under its release name, which the USE home holds as use-core-<version>.jar (Maven's layout).
    for target, name in ctx.attr.named_libs.items():
        jars = target.files.to_list()
        if len(jars) != 1 or not name.endswith(".jar"):
            fail("use_home: %s needs one .jar and a .jar name" % target.label)
        put("lib/" + name, jars[0])
    # A plugin jar under the name of its release, which the USE home holds as <Name>Plugin.jar (Maven's layout).
    for target, name in ctx.attr.named_plugins.items():
        jars = target.files.to_list()
        if len(jars) != 1 or not name.endswith(".jar"):
            fail("use_home: %s needs one .jar and a .jar name" % target.label)
        put("lib/plugins/" + name, jars[0])
    for p in ctx.files.plugins:
        if not p.basename.endswith(".jar"):
            fail("use_home: %s is not a .jar" % p.short_path)
        put("lib/plugins/" + p.basename, p)
    for f in ctx.files.resources:
        rel = f.short_path.split("/resources/", 1)[1]
        put(("lib/" + rel) if rel.startswith("plugins/") else rel, f)
    return [DefaultInfo(files = depset(files), runfiles = ctx.runfiles(files = files))]

use_home = rule(
    implementation = _use_home_impl,
    attrs = {
        "gui": attr.label(allow_single_file = [".jar"], mandatory = True),
        "plugins": attr.label_list(allow_files = [".jar"]),
        "resources": attr.label_list(allow_files = True),
        "named_libs": attr.label_keyed_string_dict(allow_files = [".jar"]),
        "named_plugins": attr.label_keyed_string_dict(allow_files = [".jar"]),
    },
)
