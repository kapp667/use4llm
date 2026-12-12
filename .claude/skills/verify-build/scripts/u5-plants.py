"""The plants of the hidden U5 checks. Usage: python3 -I u5-plants.py <name>, run in the root of the clone.
A plant edits files and exits non-zero (an assertion or a ValueError) when the text it edits is absent."""
import re
import sys


def edit(path, fn):
    s = open(path).read()
    n = fn(s)
    assert n != s, f"{path}: nothing changed"
    open(path, "w").write(n)


def call_end(s, open_paren):
    depth = 0
    for i in range(open_paren, len(s)):
        depth += {"(": 1, ")": -1}.get(s[i], 0)
        if depth == 0:
            return i
    raise ValueError("unbalanced call")


def chunk_body_dropped():  # A6: body 19 belongs to no chunk
    edit("build/chunks.tsv", lambda s: s.replace("K0\t0-19", "K0\t0-18", 1))


def chunk_body_repeated():  # A7: body 19 belongs to two chunks
    edit("build/chunks.tsv", lambda s: s.replace("K1\t20-39", "K1\t19-39", 1))


def chunks_range_edited():  # A3: chunks.tsv changes and ci/BUILD.bazel is not regenerated
    edit("build/chunks.tsv", lambda s: s.replace("K3\t60-79", "K3\t60-78", 1))


def plugin_noop():  # A11: the plugin jar changes, the generated spec does not
    p = "plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/Reporter.java"
    def f(s):
        s = s.rstrip()
        assert s.endswith("}")
        return s[:-1] + "\n\tpublic static int plantedNoop() {\n\t\treturn 0;\n\t}\n}\n"
    edit(p, f)


def tlc_action_lists_the_plugin():  # A12: the TlcChunk action gets use_home as a tool, so its key holds the plugin jar
    def f(s):
        i = s.index('mnemonic = "TlcChunk"')
        start = s.rindex("ctx.actions.run(", 0, i)
        end = call_end(s, start + len("ctx.actions.run"))
        assert "tools =" not in s[start:end], "the TlcChunk action already has tools"
        s = s[:i] + "tools = ctx.files._planted_use_home, " + s[i:]
        attr = '"_planted_use_home": attr.label(default = "//use-assembly:use_home", allow_files = True),'
        j = s.find("attrs = {", i)
        if j < 0:
            j = s.rindex("attrs = {", 0, i)
        return s[:j] + "attrs = {\n        " + attr + s[j + len("attrs = {"):]
    edit("build/rules/tlc.bzl", f)


def emitter_if_takes_else():  # A13: the generated step means something else than the USE call
    p = "plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java"
    # make-broken-jar.sh's `else` variant. Bodies 30 to 39 hold the first `if`, so the check runs chunk_1.
    # The default variant (drop UNCHANGED) gives a spec TLC cannot parse, whose failure names no body.
    edit(p, lambda s: s.replace("String cond = truth(f.cond(), st);", 'String cond = "FALSE";', 1))


def use_home_dropped():  # B5: the prototype CI no longer lists the USE home as data
    edit("prototypes/use-to-tla/BUILD.bazel", lambda s: re.sub(r'\s*"//use-assembly:use_home",?', "", s, count=1))


def interpreter_off_path():  # B7: the launcher's PATH loses the interpreter folder
    # The launcher line `export PATH="$S/{py}:$S/{java}/bin:$PATH"` of tlc.bzl, with the interpreter folder removed.
    edit("build/rules/tlc.bzl", lambda s: s.replace('export PATH="$S/{py}:', 'export PATH="', 1))


def unlabelable_file():  # B15: a file name with a colon, which no label accepts
    open("prototypes/use-to-tla/x:y.txt", "w").write("x\n")


globals()[sys.argv[1]]()
