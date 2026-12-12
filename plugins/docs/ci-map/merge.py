#!/usr/bin/env python3
"""Merge the four zone studies into final/map.tsv and final/branches.tsv, and count decisions.

Usage: merge.py <ci-map dir> <worktree> [<cov dir>]
map.tsv: every action row of the four zones. The ModelValidator zone lists one row per process
(580 `timeout` rows for ci/oracle/run.sh alone); its rows are collapsed to one per script and
program, with n_rows and summed seconds. A script listed by two zones keeps the rows of the zone
that owns it (the first zone in OWNER order whose closure lists it).
branches.tsv: every branch node, with node_kind normalized (`kind`), a `role` for orchestration
nodes (decision, sequencing, condition, loop, filter), `prototype`, and `executed` from the traces
of <cov dir> (bash xtrace with ${BASH_SOURCE}:${LINENO}, coverage.py data for Python).

Role rule (applies to orchestration nodes; check nodes keep role `check`):
- decision: if, elif, case arm, flag (a command-line argument or environment variable read),
  default ${X:-}, alternate ${X:+}, guard ${X:?}, if-expression, GitHub `if:`; a shell && or ||
  whose left side is a test ([, [[, test, ((, grep -q, cmp, diff -q, command -v, !); a shell ||
  whose right side does something other than stop or swallow an error.
- sequencing: a shell && whose left side is not a test (it only runs the right side after a step
  that succeeded); a shell || whose left side is not a test and whose right side only stops
  (exit, return, fail, die, usage, false, break, continue, after an optional echo) or swallows the
  status (true, :, rc=$?).
- condition: a Python and/or (a part of an if's test, counted with that if).
- loop: while/until.  filter: a Python comprehension `if`.
"""
import collections, csv, glob, os, re, sys

csv.field_size_limit(1 << 30)
root, wt = sys.argv[1], os.path.abspath(sys.argv[2])
cov = sys.argv[3] if len(sys.argv) > 3 else None
ZONES = ['use', 'mv', 'tla', 'cross']
OWNER = {'ci/verification-sync.sh': 'cross'}  # listed by use and cross; cross runs it in the light job


def read(path):
    with open(path, newline='') as f:
        rows = list(csv.reader(f, delimiter='\t', quoting=csv.QUOTE_NONE))
    return rows[0], rows[1:]


def proto(script):
    return 'yes' if 'prototypes/' in script else 'no'


def write(path, header, rows):
    with open(path, 'w', newline='') as f:
        w = csv.writer(f, delimiter='\t', quoting=csv.QUOTE_NONE, escapechar='\\', lineterminator='\n')
        w.writerow(header)
        w.writerows(rows)


# ---- map.tsv
out, seen_scripts = [], collections.defaultdict(set)
for z in ZONES:
    h, rows = read(os.path.join(root, z, 'actions.tsv'))
    ix = {k: i for i, k in enumerate(h)}
    for r in rows:
        r = (r + [''] * len(h))[:len(h)]
        seen_scripts[r[ix['script']]].add(z)
    groups = collections.OrderedDict()
    for r in rows:
        r = (r + [''] * len(h))[:len(h)]
        s = r[ix['script']]
        if OWNER.get(s, z) != z:
            continue
        key = (s, re.sub(r'^\S+#\d+ ', '', r[ix['action']])) if z == 'mv' else (s, r[ix['action']], len(groups))
        groups.setdefault(key, []).append(r)
    for key, rs in groups.items():
        first = list(rs[0])
        if len(rs) > 1:
            secs = [float(x[ix['seconds']]) for x in rs if re.fullmatch(r'[\d.]+', x[ix['seconds']] or '')]
            first[ix['action']] = key[1]
            first[ix['seconds']] = '%.1f' % sum(secs) if secs else first[ix['seconds']]
            for col in ('reads', 'writes', 'command'):
                first[ix[col]] = first[ix[col]][:300] + ' (first of %d rows; mv/actions.tsv has all)' % len(rs)
        first = [c[:2000] for c in first]
        out.append([z, proto(first[ix['script']]), str(len(rs))] + first[1:])
mh = ['zone', 'prototype', 'n_rows'] + h[1:]
write(os.path.join(root, 'final', 'map.tsv'), mh, out)

# ---- traces
executed_sh, executed_py, traced_scripts = collections.defaultdict(set), collections.defaultdict(set), set()
if cov:
    pat = re.compile(r'^\++ (\S+):(\d+) ')
    for f in glob.glob(os.path.join(cov, '*.lines')):
        for line in open(f, errors='replace'):
            m = pat.match(line)
            if m:
                executed_sh[m.group(1)].add(int(m.group(2)))
    try:
        import coverage
        data = coverage.CoverageData(basename=os.path.join(cov, 'py', '.coverage'))
        data.read()
        for fn in data.measured_files():
            executed_py[os.path.abspath(fn)] |= set(data.lines(fn) or [])
    except Exception as e:  # no data: Python nodes stay "no-data"
        print('coverage data not read:', e, file=sys.stderr)


def sh_lines(script):
    """Executed lines of script, matching trace paths that end with the script's path."""
    full = os.path.join(wt, script)
    lines, found = set(), False
    for p, ls in executed_sh.items():
        q = os.path.normpath(p if os.path.isabs(p) else p)
        if q == full or q == script or q.endswith('/' + script) or \
                (not os.path.isabs(q) and '/' in q and full.endswith('/' + q.lstrip('./'))):
            lines |= ls
            found = True
    return lines if found else None  # None: the script never ran in the rerun jobs


def py_lines(script):
    full = os.path.join(wt, script)
    found = [ls for p, ls in executed_py.items() if p == full or p.endswith('/' + script)]
    return set().union(*found) if found else None  # None: no coverage data (never ran, or ran under python3 -I)


# ---- branches.tsv
SH_KIND = {'&&': 'and', '||': 'or', 'and': 'and', 'or': 'or', 'flag-read': 'flag', 'arg-read': 'flag',
           'env': 'flag', '${X:-}': 'default', '${X:?}': 'guard', '${X:+}': 'alternate',
           'gha-step-if': 'if', 'gha-job-if': 'if'}
PY_KIND = {'py-if': 'if', 'py-and': 'py-and', 'py-or': 'py-or', 'and': 'py-and', 'or': 'py-or',
           'py-ifexp': 'ifexp', 'py-while': 'while', 'arg-read': 'flag', 'flag-read': 'flag', 'env': 'flag'}
TEST = re.compile(r'^\s*(!\s*)?(\[\[?|test\b|\(\(|grep\b[^|;]*\s-[a-zA-Z]*q|cmp\b|diff\b[^|;]*-q|command -v|'
                  r'git (diff|merge-base)\b[^|;]*--(quiet|is-ancestor)|\[\s)')
STOP = re.compile(r'^\s*\{?\s*((echo|printf|sed|cat)\b[^;]*;\s*)*(exit|return|fail|die|usage|false|break|continue|true|:|rc=\$\?|status=\$\?)\b')


def left_of(text, op):
    i = text.find(op)
    left = text[:i] if i >= 0 else text
    return re.split(r';|\$\(|\bthen\b|\bdo\b|\bif\b|\belif\b|\bwhile\b|\{|\(\s', left)[-1]


def role(kind, text, cls, is_py):
    if cls == 'check':
        return 'check'
    if kind in ('if', 'elif', 'case-arm', 'flag', 'default', 'guard', 'alternate', 'ifexp'):
        return 'decision'
    if kind in ('while', 'until'):
        return 'loop'
    if kind in ('py-and', 'py-or'):
        return 'condition'
    if kind == 'comp-if':
        return 'filter'
    if kind in ('and', 'or'):
        op = '&&' if kind == 'and' else '||'
        if kind == 'or' and re.match(r'\s*(true|:)\s*($|;|\))', text[text.find(op) + 2:]):
            return 'sequencing'
        if TEST.match(left_of(text, op)):
            return 'decision'
        if kind == 'and':
            return 'sequencing'
        right = text[text.find(op) + 2:] if op in text else ''
        return 'sequencing' if STOP.match(right) else 'decision'
    return 'other:' + kind


GHA_IF = {(r[0], r[1]): r[2] for r in read(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'gha-if-outcomes.tsv'))[1]}
bh = ['zone', 'script', 'line', 'node_kind', 'kind', 'role', 'class', 'prototype', 'executed', 'text', 'drives_action', 'evidence']
brows, seen = [], set()
mismatch = collections.Counter()
for z in ZONES:
    h, rows = read(os.path.join(root, z, 'branches.tsv'))
    ix = {k: i for i, k in enumerate(h)}
    for r in rows:
        r = (r + [''] * len(h))[:len(h)]
        s, ln, nk, text, cls = r[ix['script']], r[ix['line']], r[ix['node_kind']], r[ix['text']], r[ix['class']]
        if OWNER.get(s, z) != z:
            continue
        if cls == 'orchestration' and nk == '${X:?}':
            pass
        if nk == '${X:?}':
            cls = 'orchestration'  # a guard is a decision (brief); the cross zone called three of them check
        is_py = s.endswith('.py')
        base = re.sub(r'#\d+$', '', nk)
        kind = (PY_KIND if is_py else SH_KIND).get(base, base)
        key = (s, ln, kind, text)
        if key in seen:
            continue
        seen.add(key)
        path = os.path.join(wt, s)
        if os.path.isfile(path) and ln.isdigit():
            src = open(path, errors='replace').read().splitlines()
            # The TLA+ extractor collapses whitespace in `text`, and for a multi-line && or || and a
            # case arm it records the operator's or the arm's line while `text` starts at the first
            # line of the command or of the `case`. So compare with whitespace collapsed, from up
            # to 30 lines before the node's line.
            frag = ' '.join(text.split())[:12]
            n = int(ln)
            if not (0 < n <= len(src)) or frag and frag not in ' '.join(' '.join(src[max(0, n - 31):n + 40]).split()):
                mismatch[z] += 1
        if '.yml' in s:  # a workflow `if:`: executed when runs 48548153004 or 48555149326 evaluated it
            ex = GHA_IF.get((s, text), 'no-trace')
        elif not cov or s.endswith('.xml') or not ln.isdigit():
            ex = 'no-trace'
        else:
            ls = py_lines(s) if is_py else sh_lines(s)
            n = int(ln)
            if ls is None:
                ex = 'not-run'
            else:
                ex = 'yes' if n in ls or (kind == 'case-arm' and n + 1 in ls) else 'no'
        brows.append([z, s, ln, nk, kind, role(kind, text, cls, is_py), cls, proto(s), ex, text[:200],
                      r[ix['drives_action']], r[ix['evidence']]])
write(os.path.join(root, 'final', 'branches.tsv'), bh, brows)
print('map rows', len(out), 'branch rows', len(brows), 'line mismatches', dict(mismatch), file=sys.stderr)

# ---- counts
def table(rows, title):
    print('## ' + title)
    print('zone\tscope\tnodes\torchestration\tdecision\tsequencing\tcondition\tloop\tfilter\tcheck\tdecision_executed\tdecision_not_executed\tdecision_no_trace')
    for z in ZONES + ['all']:
        for scope in ('all', 'no-prototype'):
            rs = [r for r in rows if (z == 'all' or r[0] == z) and (scope == 'all' or r[7] == 'no')]
            c = collections.Counter(r[5] for r in rs)
            d = [r for r in rs if r[5] == 'decision']
            e = collections.Counter('no-trace' if r[8] == 'not-run' else r[8] for r in d)
            print('\t'.join(map(str, [z, scope, len(rs), sum(1 for r in rs if r[6] == 'orchestration'), c['decision'],
                                      c['sequencing'], c['condition'], c['loop'], c['filter'], c['check'],
                                      e['yes'], e['no'], e['no-trace']])))


table(brows, 'branch nodes per zone')
