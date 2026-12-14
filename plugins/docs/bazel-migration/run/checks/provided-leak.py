#!/usr/bin/env python3
"""Claim: a dependency that a module declares with scope `provided` reaches no downstream module's
dependencies, as in Maven.

Usage (Bazel build): provided-leak.py <upstream deps-list.txt> <aquery dump.json> <downstream label> [own.txt]
  The dump is `bazel aquery --config=ci --include_param_files --output=jsonproto 'mnemonic(Javac, //...)'`.
  The check reads the `--direct_dependencies` of the Javac action of <downstream label>. It never reads the
  compile classpath: a `neverlink` jar (a provided dependency) stays on the compile classpath of every dependent
  by design, and strict Java deps refuses a source that uses it. A provided jar among the direct dependencies is a
  leak: the module declared it.
Usage (Maven base): provided-leak.py <upstream deps-list.txt> <downstream classpath.txt> [own.txt]
  classpath.txt holds one coordinate per line, group:artifact[:classifier]:version, as the downstream module's
  own `dependency:list` has it.
  deps-list.txt is the output of `mvn dependency:list` for the upstream module.
Pass predicate: no coordinate of the downstream dependencies is a `provided` coordinate of the upstream module
  that the downstream module does not itself declare (own.txt, same format as classpath.txt). Exit 0 on pass,
  1 on fail.
Broken variant: a direct dependency on use-gui's provided Lombok in the TLA+ plugin's Javac action.
"""
import json
import re
import sys

# A Maven jar in a rules_jvm_external repository: .../maven+m2_x/<group path>/<artifact>/<version>/<file>.jar
JAR = re.compile(r"maven\+m2_[A-Za-z0-9_]+/(.+)/([^/]+)/([^/]+)/([^/]+)\.jar$")


def coords(path, scope=None):
    out = set()
    for line in open(path):
        p = line.split(" -- ")[0].strip().split(":")
        if len(p) >= 5:
            g, a, v, s = p[0], p[1], p[-2], p[-1].split()[0]
            cl = p[3] if len(p) == 6 else ""
            if scope is None or s == scope:
                out.add(":".join([g, a] + ([cl] if cl else []) + [v]))
        elif len(p) in (3, 4) and scope is None:
            out.add(":".join(p))
    return out


def jar_coord(path):
    """`g:a[:classifier]:v` of a Maven jar path of the Bazel build, or None for any other jar."""
    m = JAR.search(path)
    if not m:
        return None
    group, artifact, version, name = m.group(1).replace("/", "."), m.group(2), m.group(3), m.group(4)
    cl = re.fullmatch(re.escape(artifact) + "-" + re.escape(version) + r"-(.+)", re.sub(r"^(header_|processed_)", "", name))
    return ":".join([group, artifact] + ([cl.group(1)] if cl else []) + [version])


def direct_dependencies(dump_path, label):
    """The coordinates of the Maven jars in `--direct_dependencies` of the Javac action of `label`."""
    with open(dump_path) as f:
        dump = json.load(f)
    labels = {t["id"]: t["label"] for t in dump.get("targets", [])}
    found = None
    for a in dump.get("actions", []):
        if a.get("mnemonic") != "Javac" or labels.get(a.get("targetId")) != label:
            continue
        args = a["arguments"] + (a["paramFiles"][0]["arguments"] if "paramFiles" in a else [])
        if "--direct_dependencies" not in args:
            continue
        i = args.index("--direct_dependencies") + 1
        jars = []
        while i < len(args) and not args[i].startswith("--"):
            jars.append(args[i])
            i += 1
        found = (found or set()) | {c for c in map(jar_coord, jars) if c}
    if found is None:
        print(f"ERROR no Javac action with --direct_dependencies for {label} in {dump_path}", file=sys.stderr)
        sys.exit(2)
    return found


def drop_classifier(c):
    p = c.split(":")
    return ":".join([p[0], p[1], p[-1]])


def main(argv):
    provided = coords(argv[1], "provided")
    if argv[2].endswith(".json"):
        down = direct_dependencies(argv[2], argv[3])
        own = coords(argv[4]) if len(argv) > 4 else set()
    else:
        down = coords(argv[2])
        own = coords(argv[3]) if len(argv) > 3 else set()
    # A direct dependency on a classifier jar of a provided coordinate is the same leak.
    own_plain = {drop_classifier(c) for c in own}
    provided_plain = {drop_classifier(c) for c in provided}
    leaks = sorted(c for c in down if drop_classifier(c) in provided_plain and drop_classifier(c) not in own_plain)
    for l in leaks:
        print("LEAK " + l)
    print(f"upstream provided: {len(provided)}; downstream classpath: {len(down)}; leaks: {len(leaks)}")
    print("PASS" if not leaks else "FAIL")
    return 0 if not leaks else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
