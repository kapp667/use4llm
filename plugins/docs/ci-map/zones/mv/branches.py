#!/usr/bin/env python3
"""Every branch node of the zone's scripts, one row each, for branches.tsv.

Usage: branches.py <worktree> <closure.txt> <drives.tsv>
Shell scripts are parsed with `shfmt --to-json`, Python scripts with `ast`; a script that is
mostly awk keeps its awk inside one shell word, so awk's own branches are not listed (a limit).
Node kinds: if, elif, case-arm, and, or, default (${X:-}), alternate (${X:+}), while, until,
flag (a command-line argument the script reads: $1..$9, $@, $#, sys.argv), py-if, py-while,
py-and, py-or, py-ifexp.
Class, a rule on the syntax tree. The arms of a node are the code it runs conditionally: then and
plain else of an if, the right side of && and ||, the body of a case arm or a loop, the values
after the first of a Python and/or, both values of an if-expression. A node is "check" when one
of its arms (functions excluded) fails: exit or return with a literal status other than 0 and 2,
sets to a non-zero literal a variable the script later exits with, prints a line containing
FAIL, calls a function of the same script whose body fails by these rules, or in Python calls sys.exit with a string or a status other than 0 and 2, or raises. Every
other node is "orchestration": its arms only choose which commands run, or fail with status 2,
which these scripts use for usage and missing-input errors. flag, default and alternate nodes
read an input and are always "orchestration".
v3 (final/ step 2) adds four failing arms and one exception. An arm also fails when it appends to an
array named problems, failures or errors; adds to or sets non-zero a counter named fail, failed,
failures, errors or bad (arithmetic included); sets a variable named check or verdict to a literal
other than ok; or prints a message and then returns with no status (a judge function whose output is
the verdict). An && or || node whose left side is a step that can only fail to run (cd, mkdir, pushd,
source, ., cp, mv, rm, ln, touch, mktemp) is "orchestration": its arm stops on error, it judges nothing.
A call inside a command substitution captures output and does not fail the arm. An and/or node inside
the condition of an if or a loop takes the class of that if or loop. In Python an arm that returns a
string literal labels a result (summarize.py's kind) and fails.
drives.tsv maps "script<TAB>line" to the action a node drives; a missing row leaves "-".
"""
import ast, json, os, re, subprocess, sys

wt, closure_path, drives_path = sys.argv[1:4]
drives = {}
if os.path.exists(drives_path):
    for l in open(drives_path):
        p = l.rstrip('\n').split('\t')
        if len(p) >= 3:
            drives[(p[0], p[1])] = p[2]
scripts = sorted({l.split('\t')[0] for l in open(closure_path) if l.strip()} |
                 {l.split('\t')[1] for l in open(closure_path) if l.strip()})
scripts = [s for s in scripts if re.search(r'\.(sh|py)$', s) or s.endswith('/java')]
def lit(w):
    """The literal text of a shfmt Word: Lit values, quoted parts, $name for a parameter."""
    out = ''
    for p in (w or {}).get('Parts', []):
        if p.get('Type') == 'Lit' or 'Value' in p and p.get('Type') in (None, 'SglQuoted'):
            out += p.get('Value', '')
        elif p.get('Type') == 'DblQuoted':
            out += lit(p)
        elif p.get('Type') == 'ParamExp':
            out += '$' + p.get('Param', {}).get('Value', '')
    return out


FAIL_FUNCS = set()  # functions of the current script whose body fails; filled by shell()


def sh_fails(n, status_vars):
    """True when the shell subtree n (functions excluded) fails as the class rule says."""
    if isinstance(n, list):
        calls = [[lit(a) for a in ((x.get('Cmd') or {}).get('Args') or [])] for x in n
                 if isinstance(x, dict) and (x.get('Cmd') or {}).get('Type') == 'CallExpr']
        if any(c[:1] in (['echo'], ['printf']) for c in calls) and ['return'] in calls:
            return True
        return any(sh_fails(x, status_vars) for x in n)
    if not isinstance(n, dict) or n.get('Type') in ('FuncDecl', 'CmdSubst'):
        return False
    if n.get('Type') == 'CallExpr':
        for a in n.get('Assigns') or []:
            name = (a.get('Name') or {}).get('Value', '')
            val = a.get('Value') or {}
            v = lit(val)
            arith = any(p.get('Type') == 'ArithmExp' for p in val.get('Parts', []))
            if a.get('Append') and name in ('problems', 'failures', 'errors'):
                return True
            if name in ('fail', 'failed', 'failures', 'errors', 'bad') and (arith or v not in ('', '0')):
                return True
            if name in ('check', 'verdict') and v and v != 'ok' and not v.startswith('$'):
                return True
        args = [lit(a) for a in n.get('Args') or []]
        if args[:1] and args[0] in FAIL_FUNCS:
            return True
        if args[:1] in (['exit'], ['return']) and len(args) > 1 and args[1].isdigit() \
                and args[1] not in ('0', '2'):
            return True
        if args[:1] in (['echo'], ['printf']) and any('FAIL' in a for a in args[1:]):
            return True
        for a in n.get('Assigns') or []:
            v = lit(a.get('Value'))
            if a.get('Name', {}).get('Value') in status_vars and v.isdigit() and v != '0':
                return True
    return any(sh_fails(v, status_vars) for k, v in n.items() if k not in ('Pos', 'End'))


def status_vars_of(j):
    """Variables the script exits or returns with: exit "$fail"."""
    found = set()

    def walk(n):
        if isinstance(n, list):
            for x in n:
                walk(x)
        elif isinstance(n, dict):
            if n.get('Type') == 'CallExpr':
                args = [lit(a) for a in n.get('Args') or []]
                if args[:1] in (['exit'], ['return']) and len(args) > 1 and args[1].startswith('$'):
                    found.add(args[1][1:])
            for v in n.values():
                walk(v)
    walk(j)
    return found


def py_fails(nodes):
    for top in nodes:
        for n in ast.walk(top):
            if isinstance(n, ast.Raise):
                return True
            if isinstance(n, ast.Return) and isinstance(n.value, ast.Constant) and isinstance(n.value.value, str):
                return True
            if isinstance(n, ast.Call) and ast.unparse(n.func) == 'sys.exit' and n.args:
                a = n.args[0]
                if isinstance(a, ast.Constant) and a.value not in (0, 2, None) or \
                        isinstance(a, (ast.JoinedStr, ast.BinOp)):
                    return True
            if isinstance(n, ast.Call) and ast.unparse(n.func) == 'print' and 'FAIL' in ast.unparse(n):
                return True
    return False


def src_slice(lines, a, b):
    return ' '.join(x.strip() for x in lines[a - 1:b]).replace('\t', ' ')[:200]


def shell(rel):
    path = os.path.join(wt, rel)
    lines = open(path, errors='replace').read().splitlines()
    j = json.loads(subprocess.run(['shfmt', '--to-json'], input='\n'.join(lines) + '\n',
                                  capture_output=True, text=True, check=True).stdout)
    rows = []
    in_func = [0]
    status_vars = status_vars_of(j)
    # A call to a function of the script whose body fails counts as failing (judge.sh's fail).
    FAIL_FUNCS.clear()
    for f in [x for x in (j.get('Stmts') or []) if (x.get('Cmd') or {}).get('Type') == 'FuncDecl']:
        if sh_fails(f['Cmd'].get('Body'), status_vars):
            FAIL_FUNCS.add(f['Cmd']['Name']['Value'])

    cond_cls = [None]

    def add(kind, pos, end=None, arms=None):
        ln = pos['Line']
        text = src_slice(lines, ln, (end or pos)['Line'])
        cls = 'check' if arms is not None and sh_fails(arms, status_vars) else 'orchestration'
        if kind in ('and', 'or') and cond_cls[0]:
            cls = cond_cls[0]
        rows.append((ln, kind, text, cls))
        return cls

    def walk_cond(cond, cls):
        saved, cond_cls[0] = cond_cls[0], cls
        walk(cond, None)
        cond_cls[0] = saved

    def walk(n, parent_kind=None):
        if isinstance(n, list):
            for x in n:
                walk(x, parent_kind)
            return
        if not isinstance(n, dict):
            return
        t = n.get('Type')
        if t == 'IfClause':
            els = n.get('Else') or {}
            arms = [n.get('Then')] + ([] if els.get('Cond') else [els.get('Then')])
            cls = add('elif' if parent_kind == 'else' else 'if', n['Pos'], n.get('End'), arms)
            for k, v in n.items():
                if k == 'Cond':
                    walk_cond(v, cls)
                elif k not in ('Pos', 'End'):
                    walk(v, 'else' if k == 'Else' and isinstance(v, dict) and v.get('Cond') else None)
            return
        if t == 'CaseClause':
            for it in n.get('Items', []):
                add('case-arm', it['Pos'], None, it.get('Stmts'))
        if t == 'WhileClause':
            cls = add('until' if n.get('Until') else 'while', n['Pos'], None, n.get('Do'))
            walk_cond(n.get('Cond'), cls)
            walk(n.get('Do'), None)
            return
        if t == 'BinaryCmd' and n.get('Op') in ('&&', '||'):
            left = [lit(a) for a in (((n.get('X') or {}).get('Cmd') or {}).get('Args') or [])]
            step = left[:1] and left[0] in ('cd', 'mkdir', 'pushd', 'source', '.', 'cp', 'mv', 'rm',
                                            'ln', 'touch', 'mktemp')
            add('and' if n['Op'] == '&&' else 'or', n['OpPos'], None, None if step else n.get('Y'))
        if t == 'ParamExp':
            name = n.get('Param', {}).get('Value', '')
            op = (n.get('Exp') or {}).get('Op')
            if op == ':-':
                add('default', n['Pos'])
            elif op == ':+':
                add('alternate', n['Pos'])
            # A positional parameter read outside a function is a command-line argument.
            if re.fullmatch(r'[1-9@#*]', name) and not in_func[0]:
                add('flag', n['Pos'])
        if t == 'FuncDecl':
            in_func[0] += 1
        for k, v in n.items():
            if k not in ('Pos', 'End'):
                walk(v, None)
        if t == 'FuncDecl':
            in_func[0] -= 1
    walk(j)
    return rows


def python(rel):
    path = os.path.join(wt, rel)
    src = open(path).read()
    lines = src.splitlines()
    rows = []
    tree = ast.parse(src)
    test_cls = {}
    for n in ast.walk(tree):
        if isinstance(n, (ast.If, ast.While, ast.IfExp)):
            arms = n.body + [x for x in n.orelse if not isinstance(x, ast.If)] if isinstance(n, ast.If) \
                else n.body if isinstance(n, ast.While) else [n.body, n.orelse]
            c = 'check' if py_fails(arms) else 'orchestration'
            for b in ast.walk(n.test):
                if isinstance(b, ast.BoolOp):
                    test_cls.setdefault(id(b), c)
    for n in ast.walk(tree):
        kind, arms = None, []
        if isinstance(n, ast.If):
            kind, arms = 'py-if', n.body + [x for x in n.orelse if not isinstance(x, ast.If)]
        elif isinstance(n, ast.While):
            kind, arms = 'py-while', n.body
        elif isinstance(n, ast.IfExp):
            kind, arms = 'py-ifexp', [n.body, n.orelse]
        elif isinstance(n, ast.BoolOp):
            kind, arms = 'py-and' if isinstance(n.op, ast.And) else 'py-or', n.values[1:]
        elif isinstance(n, ast.Subscript) and ast.unparse(n.value) == 'sys.argv':
            kind = 'flag'
        if kind:
            rows.append((n.lineno, kind, src_slice(lines, n.lineno, getattr(n, 'end_lineno', n.lineno)),
                         test_cls.get(id(n)) or ('check' if py_fails(arms) else 'orchestration')))
    return rows


print('\t'.join('zone script line node_kind text class drives_action evidence'.split()))
for rel in scripts:
    if not os.path.isfile(os.path.join(wt, rel)) or rel.startswith('.github') or rel.endswith('.xml'):
        continue
    rows = python(rel) if rel.endswith('.py') else shell(rel)
    seen = set()
    for ln, kind, text, cls in sorted(rows):
        key = (ln, kind, text)
        if key in seen:
            kind = kind + '#%d' % sum(1 for s in seen if s[0] == ln and s[1].startswith(kind))
        seen.add((ln, kind, text))
        print('\t'.join(['ModelValidator', rel, str(ln), kind, text, cls,
                         drives.get((rel, str(ln)), '-'), 'measured: %s:%d, parsed by %s' %
                         (rel, ln, 'ast' if rel.endswith('.py') else 'shfmt --to-json')]))
