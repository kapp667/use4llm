#!/usr/bin/env python3
"""Mechanical closure of the scripts that CI reaches.

Usage: closure.py REPO OUTDIR

Roots: every `run:` step of .github/workflows/*.yml (per workflow and job) and every
<executable>/<argument> of a POM exec. A caller references a tracked .sh/.py file when its
comment-stripped text holds the file's repository path, its path relative to the caller's
folder (preceded by / " ' space ( = or line start), a glob that matches it, or, for Python,
an import of a sibling module. The match is a textual over-approximation: a script named
in an echo string counts as called. Writes closure-all.txt, closure.txt (cross-cutting
roots only) and not-called.txt.
"""
import ast, fnmatch, os, re, subprocess, sys
import yaml

repo, out = sys.argv[1], sys.argv[2]
tracked = subprocess.run(["git", "-C", repo, "ls-files", "*.sh", "*.py"],
                         capture_output=True, text=True, check=True).stdout.split()
tracked_set = set(tracked)

# Cross-cutting entry points: (workflow, job) pairs, job None means every job.
CROSS = {("pr.yml", "changes"), ("pr.yml", "light"), ("full.yml", "report"), ("ci.yml", None),
         ("upstream-intake.yml", None), ("upstream-watch.yml", None),
         ("metrics-collection.yml", None), ("release.yml", None), ("maven.yml", "shared")}


def strip_comments(text, kind):
    if kind == "xml":
        return re.sub(r"<!--.*?-->", "", text, flags=re.S)
    return "\n".join(l for l in text.splitlines() if not l.lstrip().startswith("#"))


VAR = re.compile(r'\$\{?(\w+)\}?')


def shell_vars(text, caller_dir):
    """Resolve path variables: X=$(cd "$(dirname "$0")/.." && pwd), X="$Y/sub", for X in glob."""
    env = {}
    for m in re.finditer(r'^\s*(?:(?:local|readonly|export)\s+)?(\w+)=(.*)$|for (\w+) in ([^;]*);', text, re.M):
        name, val = (m.group(1), m.group(2)) if m.group(1) else (m.group(3), m.group(4))
        d = re.search(r'dirname[^)]*\)"?((?:/\.\.)*)', val)
        if d:
            env[name] = os.path.normpath(os.path.join(caller_dir or ".", "." + d.group(1)))
            continue
        val = val.strip().strip('"\'')
        val = VAR.sub(lambda v: env.get(v.group(1), v.group(0)), val).replace('"', "")
        if "$" not in val and "/" in val:
            env[name] = os.path.normpath(val).rstrip("/")
    return env


def refs(text, caller_dir, caller=None):
    env = shell_vars(text, caller_dir)
    text = VAR.sub(lambda v: env.get(v.group(1), v.group(0)), text)
    text = re.sub(r":![^'\"\s]*", "", text)  # git pathspec exclusions name files, not calls
    found = set()
    for tok in re.findall(r'[\w./*${}\[\]@+-]*\.(?:sh|py)(?![\w.])', text):
        tok = re.sub(r'\$\{?[\w\[\]@]+\}?', '*', tok)
        if not tok or tok in ("*.sh", "*.py"):
            continue
        cands = {os.path.normpath(tok)}
        if not tok.startswith("*"):
            cands.add(os.path.normpath(os.path.join(caller_dir or ".", tok.lstrip("/"))))
        for c in cands:
            hits = fnmatch.filter(tracked, c) if "*" in c else ([c] if c in tracked_set else [])
            found.update(h for h in hits if h != caller)
    return found


def script_refs(path):
    full = os.path.join(repo, path)
    try:
        text = open(full, encoding="utf-8", errors="replace").read()
    except OSError:
        return set()
    d = os.path.dirname(path)
    found = refs(strip_comments(text, "py" if path.endswith(".py") else "sh"), d, path)
    if path.endswith(".py"):
        try:
            tree = ast.parse(text)
        except SyntaxError:
            tree = None
        for n in ast.walk(tree) if tree else []:
            names = []
            if isinstance(n, ast.Import):
                names = [a.name for a in n.names]
            elif isinstance(n, ast.ImportFrom) and n.module:
                names = [n.module]
            for m in names:
                cand = os.path.join(d, m.replace(".", "/") + ".py")
                if cand in tracked_set:
                    found.add(cand)
    return found


roots = []  # (root label, text, is_cross)
wfdir = os.path.join(repo, ".github/workflows")
for wf in sorted(os.listdir(wfdir)):
    if not wf.endswith(".yml"):
        continue
    doc = yaml.safe_load(open(os.path.join(wfdir, wf)))
    for job, spec in (doc.get("jobs") or {}).items():
        text = "\n".join(s.get("run", "") for s in spec.get("steps") or [] if isinstance(s, dict))
        cross = (wf, job) in CROSS or (wf, None) in CROSS
        roots.append((f".github/workflows/{wf}#{job}", strip_comments(text, "sh"), cross))
for pom in subprocess.run(["git", "-C", repo, "ls-files", "*pom.xml"], capture_output=True,
                          text=True, check=True).stdout.split():
    text = strip_comments(open(os.path.join(repo, pom)).read(), "xml")
    execs = "\n".join(re.findall(r"<(?:executable|argument)>(.*?)</", text))
    execs = execs.replace("${repo}/", "").replace("${project.basedir}/", "")
    roots.append((pom, execs, False))


def close(root_list):
    callers = {}  # script -> set of callers
    todo = []
    for label, text, _ in root_list:
        for s in refs(text, ""):
            callers.setdefault(s, set()).add(label)
            todo.append(s)
    seen = set()
    while todo:
        s = todo.pop()
        if s in seen:
            continue
        seen.add(s)
        for c in script_refs(s):
            callers.setdefault(c, set()).add(s)
            todo.append(c)
    return callers


def write(name, callers):
    with open(os.path.join(out, name), "w") as f:
        for s in sorted(callers):
            f.write(f"{s}\t{','.join(sorted(callers[s]))}\n")


all_c = close(roots)
write("closure-all.txt", all_c)
write("closure.txt", close([r for r in roots if r[2]]))
with open(os.path.join(out, "not-called.txt"), "w") as f:
    for t in tracked:
        if t not in all_c and not t.startswith("prototypes/use-to-tla/units/"):
            f.write(t + "\n")
