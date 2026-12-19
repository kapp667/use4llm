"""A stand-in for `bazel` on the PATH of the buildgen tests. Test code only.

`query` prints, as source-file labels, every file the model's source globs own, which is what
`bazel query 'kind("source file", deps(//...))'` lists for the generated targets. Every other
command (the lock pin, `version`, `info`) succeeds and prints nothing. The command lines are
appended to $FAKE_BAZEL_LOG when it is set.
"""
import os
import re
import sys
import tomllib


def glob_re(pattern):
    out, i = "", 0
    while i < len(pattern):
        if pattern.startswith("**/", i):
            out += "(?:.*/)?"
            i += 3
        elif pattern.startswith("**", i):
            out += ".*"
            i += 2
        elif pattern[i] == "*":
            out += "[^/]*"
            i += 1
        elif pattern[i] == "?":
            out += "[^/]"
            i += 1
        else:
            out += re.escape(pattern[i])
            i += 1
    return re.compile(out + r"\Z")


def find_root():
    d = os.getcwd()
    while d != "/":
        if os.path.exists(os.path.join(d, "build", "model.toml")):
            return d
        d = os.path.dirname(d)
    sys.exit("fake bazel: no build/model.toml above " + os.getcwd())


def owned_sources(root):
    with open(os.path.join(root, "build", "model.toml"), "rb") as f:
        model = tomllib.load(f)
    all_files = []
    for d, ds, fs in os.walk(root):
        ds[:] = [x for x in ds if x != ".git"]
        all_files += [os.path.relpath(os.path.join(d, x), root) for x in fs]
    labels = set()
    for m in model.get("module", []):
        src = m.get("sources", {})
        pats = [glob_re(g) for k in ("main", "test", "it") for g in src.get(k, [])]
        base = m["path"] + "/"
        for rel in all_files:
            if rel.startswith(base) and any(p.match(rel[len(base):]) for p in pats):
                labels.add(f"//{m['path']}:{rel[len(base):]}")
    return sorted(labels)


def main(argv):
    log = os.environ.get("FAKE_BAZEL_LOG")
    if log:
        with open(log, "a") as f:
            f.write(" ".join(argv) + "\n")
    args = [a for a in argv if not a.startswith("--")]
    if args and args[0] == "query":
        for label in owned_sources(find_root()):
            print(label)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
