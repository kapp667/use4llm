"""file_tree: a folder of the runfiles that holds the named files, one symlink per file.

Hand-written. A test names the folder by its runfiles path (`@runfiles/build/junit/junit4`) and reads the files in it.
"""

def _file_tree_impl(ctx):
    files = []
    for target, name in ctx.attr.named.items():
        srcs = target.files.to_list()
        if len(srcs) != 1:
            fail("file_tree: %s needs one file, not %d" % (target.label, len(srcs)))
        out = ctx.actions.declare_file(ctx.label.name + "/" + name)
        ctx.actions.symlink(output = out, target_file = srcs[0])
        files.append(out)
    return [DefaultInfo(files = depset(files), runfiles = ctx.runfiles(files = files))]

file_tree = rule(
    implementation = _file_tree_impl,
    doc = "A folder of symlinks, each named by the value of its label in `named`.",
    attrs = {
        "named": attr.label_keyed_string_dict(allow_files = True, mandatory = True),
    },
)
