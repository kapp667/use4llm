#!/usr/bin/env python3
"""Branch nodes of every script in closure.txt, one row per node, for branches.tsv.

Usage: branches.py <repo root> <closure.txt>
Shell: parsed with `shfmt --to-json`; nodes are if, elif, case arm, &&, ||, ${X:-..}/${X:+..}/${X-..}, while, until,
and the argument count test ([ "$#" ... ]). Python: parsed with ast; nodes are if, elif, while, and, or, conditional
expression, argparse add_argument, os.environ.get, and the comprehension filters.
class: `check` when the node's text or its branch body judges a result (FAIL, ERROR, err, findings, verdict, diff,
exit 1, sys.exit with a message, return 1, mismatch, assert), else `orchestration`. This is the extractor's rule,
recorded in the evidence column; a reader can rerun it.
"""
import ast
import json
import os
import re
import subprocess
import sys

ROOT, CLOSURE = sys.argv[1], sys.argv[2]
SHFMT = os.path.expanduser("~/.local/bin/shfmt")
CHECK = re.compile(r'FAIL|ERROR|\berr\b|finding|verdict|diff|exit 1|\$fail|fail=|bad=1|return 1|mismatch|'
                   r'sys\.exit\(["\']|\bassert\b|expected|!=\s*want|cmp |PASS|wrong|differ|STALE|malformed|refus')
EVID = "measured: extractor branches.py on origin/TLA+; class by its CHECK rule"


def cls(*texts):
	return "check" if any(CHECK.search(t or "") for t in texts) else "orchestration"


def one_line(s):
	return re.sub(r"\s+", " ", s).strip()[:160].replace("\t", " ")


def shell_nodes(rel):
	src = open(os.path.join(ROOT, rel), encoding="utf-8").read().encode()
	# shfmt 3.15 reads `[Name.jar]=v` in a declare -A list as float arithmetic and refuses it. The same-length
	# copy with `_` for `.` in such keys keeps every offset and line.
	parsed = re.sub(rb"(?m)^(\s*\[)([\w.]+)(\]=)", lambda m: m.group(1) + m.group(2).replace(b".", b"_") + m.group(3), src)
	tree = json.loads(subprocess.run([SHFMT, "-ln", "bash", "--to-json"], input=parsed, capture_output=True, check=True).stdout)
	txt = lambda n: src[n["Pos"]["Offset"]:n["End"]["Offset"]].decode(errors="replace")
	rows = []

	def walk(n, func, elif_=False):
		if isinstance(n, list):
			for v in n:
				walk(v, func)
			return
		if not isinstance(n, dict):
			return
		t = n.get("Type")
		if t == "FuncDecl":
			func = n["Name"]["Value"]
		if t == "IfClause" and "Cond" in n:
			cond = " ".join(one_line(txt(s)) for s in n["Cond"])
			body = " ".join(txt(s) for s in n.get("Then", []))
			rows.append((n["Pos"]["Line"], "elif" if elif_ else "if", cond, cls(cond, body), func))
			for k in ("Cond", "Then"):
				walk(n.get(k), func)
			e = n.get("Else")
			if e:
				if "Cond" in e:
					walk(e, func, elif_=True)
				else:
					walk(e.get("Then"), func)
			return
		if t == "CaseClause":
			for it in n["Items"]:
				pats = "|".join(one_line(txt(p)) for p in it["Patterns"])
				body = " ".join(txt(s) for s in it.get("Stmts", []))
				rows.append((it["Pos"]["Line"], "case-arm", pats + ") " + one_line(body), cls(body), func))
		if t == "WhileClause":
			cond = " ".join(one_line(txt(s)) for s in n["Cond"])
			rows.append((n["Pos"]["Line"], "until" if n.get("Until") else "while", cond, cls(cond), func))
		if t == "BinaryCmd" and n["Op"] in ("&&", "||"):
			s = txt(n)
			rows.append((n["Pos"]["Line"], n["Op"], one_line(s), cls(txt(n["Y"])), func))
		if t == "ParamExp" and isinstance(n.get("Exp"), dict) and n["Exp"].get("Op") in (":-", ":+", "-", "+", ":=", ":?"):
			rows.append((n["Pos"]["Line"], "${X" + n["Exp"]["Op"] + "}", one_line(txt(n)), "orchestration", func))
		if t == "TestClause" and '"$#"' in txt(n):
			rows.append((n["Pos"]["Line"], "argcount", one_line(txt(n)), "orchestration", func))
		for k, v in n.items():
			if k not in ("Pos", "End"):
				walk(v, func)

	walk(tree, "main")
	return rows


def py_nodes(rel):
	src = open(os.path.join(ROOT, rel), encoding="utf-8").read()
	tree = ast.parse(src)
	rows = []
	seg = lambda n: ast.get_source_segment(src, n) or ""

	def walk(n, func, elif_=False):
		if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef)):
			func = n.name
		if isinstance(n, ast.If):
			body = "\n".join(seg(s) for s in n.body)
			rows.append((n.lineno, "elif" if elif_ else "if", one_line(seg(n.test)), cls(seg(n.test), body), func))
			walk(n.test, func)
			for s in n.body:
				walk(s, func)
			if len(n.orelse) == 1 and isinstance(n.orelse[0], ast.If) and src.splitlines()[n.orelse[0].lineno - 1].lstrip().startswith("elif"):
				walk(n.orelse[0], func, elif_=True)
			else:
				for s in n.orelse:
					walk(s, func)
			return
		if isinstance(n, ast.While):
			rows.append((n.lineno, "while", one_line(seg(n.test)), cls(seg(n.test), "\n".join(seg(s) for s in n.body)), func))
		elif isinstance(n, ast.BoolOp):
			rows.append((n.lineno, "and" if isinstance(n.op, ast.And) else "or", one_line(seg(n)), cls(seg(n)), func))
		elif isinstance(n, ast.IfExp):
			rows.append((n.lineno, "ifexp", one_line(seg(n)), cls(seg(n)), func))
		elif isinstance(n, ast.comprehension):
			for c in n.ifs:
				rows.append((c.lineno, "comp-if", one_line(seg(c)), cls(seg(c)), func))
		elif isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute):
			if n.func.attr == "add_argument":
				rows.append((n.lineno, "flag", one_line(seg(n)), "orchestration", func))
			elif n.func.attr == "get" and seg(n.func.value) == "os.environ":
				rows.append((n.lineno, "env", one_line(seg(n)), "orchestration", func))
		for c in ast.iter_child_nodes(n):
			walk(c, func)

	walk(tree, "main")
	return rows


print("zone\tscript\tline\tnode_kind\ttext\tclass\tdrives_action\tevidence")
for line in open(CLOSURE, encoding="utf-8"):
	rel = line.split("\t")[0]
	rows = py_nodes(rel) if rel.endswith(".py") else shell_nodes(rel)
	for ln, kind, text, c, func in sorted(rows, key=lambda r: r[0]):
		print("\t".join(["use", rel, str(ln), kind, text, c, func, EVID]))
