#!/usr/bin/env python3
"""Branch nodes of every script of the closure.
Usage: branches.py <worktree> <closure.txt> > branches.tsv
Shell: shfmt --to-json; nodes if, elif, case arm, &&, ||, ${X:-}, ${X:+}, while, until, and positional
or flag reads ($1..$9, getopts). Python: ast; nodes if/elif, while, boolean and/or, conditional
expression, and sys.argv / argparse reads.
class: `check` when the node's own text or its branch body judges a result (fail, FAIL, exit 1,
step_failed, bad=1, sys.exit, raise, assert, a grep -q/cmp/diff/= comparison, an append to a list of
problems or findings); `orchestration` otherwise. A ${X:?} guard is `orchestration`: it refuses a missing
input before anything runs and judges no result (v2 rule, after a 30-node sample got 24 right under v1).
The class is a rule on the text, not a reading by hand: drives_action names the first command of
the branch body."""
import ast, json, os, re, subprocess, sys

wt, closure = sys.argv[1], sys.argv[2]
JUDGE = re.compile(r'\bfail\b|FAIL|exit [1-9]|step_failed|bad=1|return 1|sys\.exit|raise |\bassert\b|grep -q|\bcmp\b|\bdiff\b|"\s*!?=\s*"|-ne |-eq |\bstatus\b|(problems|found|errors|bad)\.append|mismatch')
print("zone\tscript\tline\tnode_kind\ttext\tclass\tdrives_action\tevidence")


def row(script, line, kind, text, body, col=0):
    t = " ".join(text.split())[:160].replace("\t", " ")
    b = " ".join(body.split())
    cls = "check" if kind != "${X:?}" and JUDGE.search(t + " " + b[:200]) else "orchestration"
    drive = re.split(r'[;|&]', b.strip())[0][:60] if b.strip() else ""
    print(f"tla\t{script}\t{line}\t{kind}\t{t}\t{cls}\t{drive}\tmeasured: {'shfmt --to-json' if script.endswith('.sh') or kind in ('if','elif','case-arm','&&','||') and not script.endswith('.py') else 'python ast'} node at {script}:{line}:{col}")


def src_span(src_lines, a, b):
    return "\n".join(src_lines[a - 1:b])


def shell(path, rel):
    src = open(path, errors="replace").read()
    lines = src.splitlines()
    tree = json.loads(subprocess.run(["shfmt", "--to-json"], input=src, capture_output=True, text=True, check=True).stdout)
    seen = set()

    def text(n):
        s, e = n.get("Pos", {}), n.get("End", {})
        return src.encode()[s.get("Offset", 0):e.get("Offset", 0)].decode(errors="replace") if s and e else ""

    def emit(line, kind, t, body, pos=None):
        col = (pos or {}).get("Col", 0)
        key = (line, col, kind, t)
        if key not in seen:
            seen.add(key)
            row(rel, line, kind, t, body, col)

    def walk(n, infunc=False):
        if isinstance(n, list):
            for v in n:
                walk(v, infunc)
            return
        if not isinstance(n, dict):
            return
        ty = n.get("Type")
        if ty == "IfClause":
            kind, c = "if", n
            while c and c.get("Cond"):
                cond = " ".join(text(s) for s in c["Cond"])
                body = " ; ".join(text(s) for s in c.get("Then", []))
                emit(c["Cond"][0]["Pos"]["Line"], kind, cond, body, c["Cond"][0]["Pos"])
                kind, c = "elif", c.get("Else")
            for c2 in [n] + ([n["Else"]] if n.get("Else") else []):
                pass
        elif ty == "CaseClause":
            for it in n.get("Items", []):
                pats = "|".join(text(p) for p in it.get("Patterns", []))
                emit(it["Pos"]["Line"] if "Pos" in it else n["Pos"]["Line"], "case-arm", f"case {text(n['Word'])} in {pats})",
                     " ; ".join(text(s) for s in it.get("Stmts", [])), it.get("Pos"))
        elif ty == "BinaryCmd" and n.get("Op") in ("&&", "||"):
            emit(n["OpPos"]["Line"], n["Op"], text(n), text(n["Y"]), n["OpPos"])
        elif ty == "WhileClause":
            emit(n["Pos"]["Line"], "until" if n.get("Until") else "while", " ".join(text(s) for s in n.get("Cond", [])),
                 " ; ".join(text(s) for s in n.get("Do", [])), n["Pos"])
        elif ty == "ParamExp":
            op = (n.get("Exp") or {}).get("Op")
            t = text(n)
            if op is not None and re.match(r'\$\{\w+:?[-+?=]', t):
                emit(n["Pos"]["Line"], "${X:" + t.split(":")[1][0] + "}" if ":" in t else "${X" + re.sub(r'\$\{\w+', '', t)[0] + "}", t, "", n["Pos"])
            elif not infunc and (re.fullmatch(r'\$\{?[1-9]\}?|\$#|\$@|"\$@"|\$\*', t) or n.get("Param", {}).get("Value", "") in list("123456789#@")):
                emit(n["Pos"]["Line"], "arg-read", t, "", n["Pos"])
        elif ty == "CallExpr":
            args = n.get("Args") or []
            if args and text(args[0]) == "getopts":
                emit(n["Pos"]["Line"], "flag-read", text(n), "", n["Pos"])
        for k, v in n.items():
            if k not in ("Pos", "End"):
                walk(v, infunc or ty == "FuncDecl")

    walk(tree)


def python(path, rel):
    src = open(path, errors="replace").read()
    lines = src.splitlines()
    tree = ast.parse(src)
    elifs = set()
    for n in ast.walk(tree):
        if isinstance(n, ast.If) and len(n.orelse) == 1 and isinstance(n.orelse[0], ast.If):
            elifs.add(id(n.orelse[0]))
    seg = lambda x: ast.get_source_segment(src, x) or ""
    # A branch's arms: its body, plus a plain else (an elif is its own node). A boolean operator
    # in a test takes the arms of the branch whose test holds it, so it gets that branch's class.
    arms = lambda n: "\n".join(seg(s) for s in n.body + ([] if id(n.orelse[0] if n.orelse else None) in elifs else n.orelse))
    arms_of = {}
    for n in ast.walk(tree):
        if isinstance(n, (ast.If, ast.While, ast.IfExp)):
            for m in ast.walk(n.test):
                arms_of.setdefault(id(m), arms(n) if not isinstance(n, ast.IfExp) else seg(n.body))
    for n in ast.walk(tree):
        if isinstance(n, ast.If):
            row(rel, n.lineno, "elif" if id(n) in elifs else "if", seg(n.test), arms(n), n.col_offset)
        elif isinstance(n, ast.While):
            row(rel, n.lineno, "while", seg(n.test), "\n".join(seg(s) for s in n.body), n.col_offset)
        elif isinstance(n, ast.BoolOp):
            row(rel, n.lineno, "and" if isinstance(n.op, ast.And) else "or", seg(n), arms_of.get(id(n), ""), n.col_offset)
        elif isinstance(n, ast.IfExp):
            row(rel, n.lineno, "ifexp", seg(n), seg(n.body), n.col_offset)
        elif isinstance(n, ast.Subscript) and seg(n.value) == "sys.argv":
            row(rel, n.lineno, "arg-read", seg(n), "", n.col_offset)
        elif isinstance(n, ast.Call) and seg(n.func).endswith("add_argument"):
            row(rel, n.lineno, "flag-read", seg(n), "", n.col_offset)


scripts = sorted({l.split("\t")[0] for l in open(closure) if l.split("\t")[2].strip() == "tla"})
for rel in scripts:
    p = os.path.join(wt, rel)
    (python if rel.endswith(".py") else shell)(p, rel)
