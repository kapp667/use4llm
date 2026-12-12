"""antlr3_srcjar: one ANTLR 3 grammar, built from its .gpart parts in model order.

Hand-written. The generator emits one call per grammar of a module's `sources.antlr3`."""

def _antlr3_srcjar_impl(ctx):
    if not ctx.attr.parts:
        fail("antlr3_srcjar %s: parts is empty; name the .gpart files of %s" % (ctx.label.name, ctx.attr.grammar))
    part_files = [f for t in ctx.attr.parts for f in t.files.to_list()]

    # The grammar: the parts in model order, each followed by a newline, CR characters removed.
    grammar = ctx.actions.declare_file(ctx.label.name + "/" + ctx.attr.grammar)
    ctx.actions.run_shell(
        outputs = [grammar],
        inputs = part_files,
        arguments = [f.path for f in part_files],
        env = {"OUT": grammar.path},
        command = 'mkdir -p "$(dirname "$OUT")" && for p in "$@"; do cat "$p"; echo; done | tr -d \'\\r\' > "$OUT"',
        mnemonic = "Antlr3Concat",
    )

    # ANTLR 3.5.3 writes every output into one folder, forced by -fo.
    generated = ctx.actions.declare_directory(ctx.label.name + "_gen")
    ctx.actions.run(
        executable = ctx.executable.tool,
        arguments = ["-fo", generated.path, grammar.path],
        inputs = [grammar],
        outputs = [generated],
        mnemonic = "Antlr3",
    )

    # The srcjar: every generated .java file under the package path, and nothing else.
    srcjar = ctx.actions.declare_file(ctx.label.name + ".srcjar")
    ctx.actions.run_shell(
        outputs = [srcjar],
        inputs = [generated],
        tools = [ctx.executable._zipper],
        env = {
            "ZIPPER": ctx.executable._zipper.path,
            "GEN": generated.path,
            "OUT": srcjar.path,
            "PKG": ctx.attr.package,
            "PKGPATH": ctx.attr.package.replace(".", "/"),
        },
        command = "\n".join([
            "set -e",
            'for f in "$GEN"/*.java; do',
            '  grep -q "^package $PKG;" "$f" || { echo "antlr3_srcjar: $f is outside package $PKG" >&2; exit 1; }',
            "done",
            'set -- ""',
            'for f in "$GEN"/*.java; do set -- "$@" "$PKGPATH/$(basename "$f")=$f"; done',
            'shift',
            '"$ZIPPER" c "$OUT" "$@"',
        ]),
        mnemonic = "Antlr3Srcjar",
    )
    return [DefaultInfo(files = depset([srcjar]))]

_antlr3_srcjar = rule(
    implementation = _antlr3_srcjar_impl,
    attrs = {
        "grammar": attr.string(mandatory = True),
        "package": attr.string(mandatory = True),
        "parts": attr.label_list(allow_files = [".gpart"], mandatory = True),
        "tool": attr.label(mandatory = True, executable = True, cfg = "exec"),
        "_zipper": attr.label(default = "@bazel_tools//tools/zip:zipper", executable = True, cfg = "exec"),
    },
)

def antlr3_srcjar(name, grammar, parts, package, tool):
    """The srcjar of one grammar. `parts` are the .gpart files in the order they are concatenated."""
    _antlr3_srcjar(name = name, grammar = grammar, package = package, parts = parts, tool = tool)
