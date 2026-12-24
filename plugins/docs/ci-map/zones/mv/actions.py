#!/usr/bin/env python3
"""Actions of the zone's scripts, from the strace files trace.sh wrote.

Usage: actions.py <worktree> <closure.txt> <targets.tsv> <runs dir> <run name>...
An action is a command that a script of the closure runs itself (through forks and subshells,
but not through another program). Its reads and writes are the files that it and its
descendants opened, except those opened under another closure script, which has its own actions.
Commands of a cheap tool (TRIVIAL) under 0.5 s are summed into one "glue" action per script.
targets.tsv: script<TAB>program regex<TAB>target<TAB>target_detail<TAB>hidden_deps<TAB>upstream_pom
<TAB>jvm_startup_s; the first matching row wins.
"""
import collections, os, re, sys, tempfile
TMP = os.path.join(tempfile.gettempdir(), "")

wt, closure_path, targets_path, runs = sys.argv[1:5]
names = sys.argv[5:]
here = os.path.dirname(os.path.abspath(__file__))
scripts = {l.split('\t')[0] for l in open(closure_path) if l.strip() and not l.startswith('path\t')}
scripts |= {'ci/translation-oracle/run.sh', 'ci/run-journeys.sh', 'ci/oracle/run.sh',
            'ci/oracle/compare.sh', 'ci/oracle/bounds-tests/run.sh'}
abs_scripts = {os.path.join(wt, s): s for s in scripts}
targets = [l.rstrip('\n').split('\t') for l in open(targets_path) if l.strip() and not l.startswith('#')]
TRIVIAL = {'dirname', 'basename', 'sed', 'grep', 'cat', 'mkdir', 'rm', 'cp', 'find', 'sort', 'wc',
           'tr', 'cut', 'head', 'tail', 'mktemp', 'cmp', 'split', 'chmod', 'awk', 'gawk', 'mawk',
           'date', 'touch', 'ls', 'tee', 'mv', 'uniq', 'comm', 'paste', 'env', 'bc', 'nproc', 'git',
           'sha256sum', 'printf', 'readlink', 'realpath', 'id', 'uname', 'tar', 'diff', 'sleep'}
LINE = re.compile(r'^(\d+)\s+([\d.]+)\s+(.*)$')
EXEC = re.compile(r'execve\("([^"]*)", \[(.*?)\](?:, 0x[0-9a-f]+ /\*.*?\*/)?\) = 0')
OPEN = re.compile(r'openat\([^,]*, "([^"]*)", ([A-Z_|]+)(?:, \d+)?\) = (\d+)')
CLONE = re.compile(r'(?:clone3?|vfork|fork)\(.*\) = (\d+)$|<\.\.\. (?:clone3?|vfork|fork) resumed>.*\) = (\d+)$')
EXIT = re.compile(r'\+\+\+ (?:exited with \d+|killed by \w+.*) \+\+\+')
# strace -f splits an execve that overlaps another process into "<unfinished ...>" and
# "<... execve resumed>) = 0"; the first agent's EXEC missed those (2 of the 4 java shards).
EXEC_START = re.compile(r'execve\("([^"]*)", \[(.*?)\].* <unfinished \.\.\.>$')
EXEC_DONE = re.compile(r'<\.\.\. execve resumed>.*\) = (-?\d+)')


def short(p):
    if p.startswith(wt + '/'):
        return p[len(wt) + 1:]
    if p.startswith(here + '/'):
        return '<mv>/' + p[len(here) + 1:]
    return p


def keep(p):
    return (p.startswith(wt + '/') or p.startswith(here + '/runs') or p.startswith(TMP)
            or '/.cache/' in p or '/.m2/' in p) and '/proc/' not in p


def collapse(paths):
    by = collections.defaultdict(set)
    for p in paths:
        by[os.path.dirname(p)].add(p)
    out = []
    for d, ps in sorted(by.items()):
        out += sorted(ps) if len(ps) <= 3 else ['%s/* (%d files)' % (d, len(ps))]
    return ','.join(short(x) for x in out) or '-'


def target_for(script, prog):
    for t in targets:
        if t[0] in (script, '*') and re.search(t[1], prog):
            return t[2:]
    return ['to prototype: no target rule', '-', '-', '-', '-']


def analyse(name):
    parent, execs, exit_ts, opens = {}, collections.defaultdict(list), {}, collections.defaultdict(list)
    pending = {}  # pid -> (ts, exe, argv) of an execve still unfinished
    for line in open(os.path.join(runs, name + '.strace'), errors='replace'):
        m = LINE.match(line)
        if not m:
            continue
        pid, ts, rest = int(m.group(1)), float(m.group(2)), m.group(3)
        c = CLONE.search(rest)
        if c:
            parent[int(c.group(1) or c.group(2))] = pid
            continue
        e = EXEC.search(rest)
        if e:
            argv = re.findall(r'"((?:[^"\\]|\\.)*)"', e.group(2))
            execs[pid].append((ts, e.group(1), argv))
            continue
        e = EXEC_START.search(rest)
        if e:
            pending[pid] = (ts, e.group(1), re.findall(r'"((?:[^"\\]|\\.)*)"', e.group(2)))
            continue
        d = EXEC_DONE.search(rest)
        if d:
            if pid in pending and d.group(1) == '0':
                execs[pid].append(pending[pid])
            pending.pop(pid, None)
            continue
        o = OPEN.search(rest)
        if o:
            opens[pid].append((o.group(1), bool(re.search(r'O_WRONLY|O_RDWR|O_CREAT', o.group(2)))))
            continue
        if EXIT.search(rest):
            exit_ts[pid] = ts

    def script_of(pid):
        for _, exe, argv in execs.get(pid, [])[-1:]:
            for a in [exe] + argv[:3]:
                a = os.path.normpath(os.path.join(wt, a))
                if a in abs_scripts:
                    return abs_scripts[a]
        return None

    def exec_ancestor(pid):  # nearest ancestor (or self) that ran execve
        while pid is not None and not execs.get(pid):
            pid = parent.get(pid)
        return pid

    actions = []
    for pid in execs:
        if script_of(pid):
            continue
        up = exec_ancestor(parent.get(pid))
        owner = script_of(up) if up else None
        if not owner:
            continue
        actions.append((pid, owner))
    owned = {pid for pid, _ in actions}

    def action_of(pid):
        p = pid
        while p is not None:
            if p in owned:
                return p
            if script_of(p):
                return None
            p = parent.get(p)
        return None
    files = collections.defaultdict(lambda: (set(), set()))
    for pid, ops in opens.items():
        a = action_of(pid)
        if a is None:
            continue
        for path, w in ops:
            if keep(path):
                files[a][1 if w else 0].add(path)
    rows, glue = [], collections.defaultdict(lambda: [0, 0.0, set(), set()])
    for pid, owner in sorted(actions, key=lambda x: execs[x[0]][0][0]):
        ts, exe, argv = execs[pid][-1]
        prog = os.path.basename(exe)
        secs = exit_ts.get(pid, ts) - ts
        r, w = files[pid]
        if prog in TRIVIAL and secs < 0.5:
            g = glue[owner]; g[0] += 1; g[1] += secs; g[2] |= r; g[3] |= w
            continue
        cmd = ' '.join(short(a) for a in argv)[:180].replace('\t', ' ')
        rows.append((owner, prog, cmd, r, w - set(), secs))
    for owner, g in glue.items():
        rows.append((owner, 'glue', '%d cheap commands (sed, grep, find, awk, ...)' % g[0], g[2], g[3], g[1]))
    return rows


print('\t'.join('zone script action command reads writes seconds timing_source hidden_deps target '
                'target_detail upstream_pom jvm_startup_s evidence'.split()))
count = collections.Counter()
for name in names:
    for owner, prog, cmd, r, w, secs in analyse(name):
        count[owner] += 1
        t = target_for(owner, prog if prog != 'glue' else 'glue')
        print('\t'.join(['ModelValidator', owner, '%s#%d %s' % (os.path.basename(owner), count[owner], prog), cmd,
                         collapse(r - w), collapse(w), '%.2f' % secs,
                         'measured locally under strace -f (run %s)' % name, t[2], t[0], t[1], t[3], t[4],
                         'measured: runs/%s.strace, runs/%s.xtrace' % (name, name)]))
