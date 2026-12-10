#!/usr/bin/env python3
"""Extract every branch node of the cross-cutting scripts and workflow steps into branches.tsv.

Usage: branches.py REPO CLOSURE_TXT OUT_TSV
Shell: shfmt --to-json; nodes IfClause (if/elif), CaseClause arms, BinaryCmd && and ||,
ParamExp :- := :+ :?, WhileClause (while/until), and positional/flag reads ("$1", getopts).
Python: ast If, IfExp, While, BoolOp and/or, sys.argv reads. Workflows: job and step `if:`.
Class: `check` when the branch's text exits or returns non-zero, prints to stderr, raises, or
records a failure (fail/FAIL/bad=/fails=/status=1/die); otherwise `orchestration`.
"""
import ast, json, os, re, subprocess, sys
import yaml

repo, closure, out = sys.argv[1:4]
CHECK = re.compile(r'exit [1-9]|return [1-9]|>&2|\bfail|FAIL|\bbad=|fails=|status=1|\bdie\b|raise |sys\.exit\((?!0\))|file=sys\.stderr|errors?\.append|problems\.append')
rows = []


def cls(text):
    return "check" if CHECK.search(text) else "orchestration"


def clean(t):
    return " ".join(t.split())[:160].replace("\t", " ")


def shell(path, src, label, base_line=0):
    src = re.sub(r"\$\{\{.*?\}\}", "GHA_EXPR", src)
    try:
        tree = json.loads(subprocess.run(["shfmt", "--to-json"], input=src, capture_output=True, text=True, check=True).stdout)
    except subprocess.CalledProcessError as e:
        rows.append((label, base_line, "parse-error", clean(e.stderr), "n/a", label))
        return
    b = src.encode()

    def text(n):
        return b[n["Pos"]["Offset"]:n["End"]["Offset"]].decode(errors="replace")

    def walk(n, elif_=False):
        if isinstance(n, list):
            for v in n:
                walk(v)
            return
        if not isinstance(n, dict):
            return
        t = n.get("Type")
        line = n.get("Pos", {}).get("Line", 0) + base_line
        if t == "IfClause" and "Cond" in n and n.get("Cond"):
            rows.append((label, line, "elif" if elif_ else "if", text(n).split("\n")[0], cls(text(n)), label))
        elif t == "WhileClause":
            rows.append((label, line, "until" if n.get("Until") else "while", text(n).split("\n")[0], cls(text(n)), label))
        elif t == "BinaryCmd" and n.get("Op") in ("&&", "||"):
            rows.append((label, line, n["Op"], text(n), cls(text(n["Y"])), label))
        elif t == "ParamExp" and isinstance(n.get("Exp"), dict) and n["Exp"].get("Op") in (":-", ":+", ":=", ":?", "-", "+", "=", "?"):
            rows.append((label, line, "${X" + n["Exp"]["Op"] + "}", text(n), "check" if "?" in n["Exp"]["Op"] else "orchestration", label))
        elif t == "CaseClause":
            for it in n.get("Items", []):
                rows.append((label, it["Pos"]["Line"] + base_line, "case-arm", text(it).split("\n")[0], cls(text(it)), label))
        if t == "ParamExp" and n.get("Param", {}).get("Value") in [str(i) for i in range(1, 10)] + ["@", "#", "*"]:
            rows.append((label, line, "flag-read", text(n), "orchestration", label))
        for k, v in n.items():
            if t == "IfClause" and k == "Else":
                walk(v, elif_=True)
            else:
                walk(v)

    walk(tree)


def python(path, src, label):
    tree = ast.parse(src)
    seg = lambda n: ast.get_source_segment(src, n) or ""
    for n in ast.walk(tree):
        kind = {ast.If: "if", ast.IfExp: "ifexp", ast.While: "while"}.get(type(n))
        if isinstance(n, ast.BoolOp):
            kind = "and" if isinstance(n.op, ast.And) else "or"
        if kind:
            rows.append((label, n.lineno, kind, seg(n).split("\n")[0], cls(seg(n)), label))
        if isinstance(n, ast.Attribute) and n.attr == "argv":
            rows.append((label, n.lineno, "flag-read", "sys.argv", "orchestration", label))
        if isinstance(n, ast.Call) and getattr(n.func, "attr", "") == "add_argument":
            rows.append((label, n.lineno, "flag-read", seg(n), "orchestration", label))


scripts = sorted({l.split("\t")[0] for l in open(closure) if l.strip()})
for s in scripts:
    src = open(os.path.join(repo, s), encoding="utf-8", errors="replace").read()
    (python if s.endswith(".py") else shell)(s, src, s) if s.endswith(".py") else shell(s, src, s)

CROSS = {("pr.yml", "changes"), ("pr.yml", "light"), ("full.yml", "report"), ("ci.yml", None),
         ("upstream-intake.yml", None), ("upstream-watch.yml", None), ("metrics-collection.yml", None),
         ("release.yml", None), ("maven.yml", "shared")}
wfdir = os.path.join(repo, ".github/workflows")
for wf in sorted(os.listdir(wfdir)):
    raw = open(os.path.join(wfdir, wf)).read()
    doc = yaml.safe_load(raw)
    for job, spec in (doc.get("jobs") or {}).items():
        if (wf, job) not in CROSS and (wf, None) not in CROSS:
            continue
        label = f".github/workflows/{wf}#{job}"
        if "if" in spec:
            rows.append((label, 0, "gha-job-if", str(spec["if"]), "orchestration", job))
        for st in spec.get("steps") or []:
            name = st.get("name", st.get("uses", "?"))
            if "if" in st:
                rows.append((label, 0, "gha-step-if", str(st["if"]), "orchestration", name))
            if "run" in st:
                shell(label, st["run"], f"{label}:{name}")

with open(out, "w") as f:
    f.write("zone\tscript\tline\tnode_kind\ttext\tclass\tdrives_action\tevidence\n")
    for label, line, kind, text, c, act in rows:
        f.write(f"cross\t{label}\t{line}\t{kind}\t{clean(text)}\t{c}\t{act}\tmeasured: shfmt/ast parse of {label.split(':')[0]}\n")
