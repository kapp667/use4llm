#!/usr/bin/env python3
"""Closure of the ModelValidator zone's CI entry points.

Usage: closure.py <worktree>  -> prints "<path>\t<caller>\t<line>\t<how>" to stdout.
Entry points: the exec executions of plugins/ModelValidator/checks/pom.xml and the run lines of
.github/workflows/oracle.yml. Follows script paths written as "$var/x.sh", "$var/../x.sh",
`bash x`, `python3 x`, `source x` and relative ci/... paths, resolving the variables a script
assigns from its own location ($(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd) and the like).
A variable whose value is not a path from the script's location (such as $repo in a POM) is taken
from VARS below. A file that is not a script (data read by a script) is not followed.
"""
import os, re, sys, xml.etree.ElementTree as ET

wt = os.path.abspath(sys.argv[1])
SCRIPT = re.compile(r'\.(sh|py)$')
# Values a POM or workflow gives; and the working-directory-relative variable of run-journeys.sh.
VARS = {'repo': wt, 'project.basedir': os.path.join(wt, 'plugins/ModelValidator/checks')}
REF = re.compile(r'"?\$\{?(\w+(?:\.\w+)?)\}?((?:/[\w.\-]+)+)"?')
REL = re.compile(r'(?:^|[\s;(&|])(?:bash |python3 |source |\. |exec )?((?:\.?/)?(?:ci|\.claude|use-assembly|plugins)/[\w./\-]+\.(?:sh|py))')
ASSIGN = re.compile(r'^\s*(?:local\s+)?(\w+)="?(.*?)"?\s*$')


def resolve_value(val, here, env):
    v = val
    v = v.replace('$(dirname "${BASH_SOURCE[0]}")', here).replace('$(dirname "$0")', here)
    m = re.fullmatch(r'\$\(cd "(.*)" && pwd\)', v)
    if m:
        v = m.group(1)
    for k, x in env.items():
        v = v.replace('${%s}' % k, x).replace('$%s' % k, x)
    if '$' in v or not v.startswith('/'):
        return None
    return os.path.normpath(v)


def refs(path, text):
    here = os.path.dirname(path)
    env = dict(VARS)
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        s = line.split(' #')[0]
        if s.lstrip().startswith('#'):
            continue
        a = ASSIGN.match(s)
        if a:
            r = resolve_value(a.group(2), here, env)
            if r:
                env[a.group(1)] = r
            elif a.group(2).startswith('.claude/') or a.group(2).startswith('ci/'):
                env[a.group(1)] = os.path.join(wt, a.group(2))
        # A path that follows an echo or printf in the same command, with no command substitution
        # in between, is a mention in a message, not a call.
        def said(m):
            before = re.split(r'[;&|]', s[:m.start()])[-1]
            return bool(re.search(r'\b(echo|printf)\b', before)) and '$(' not in before
        for m in REF.finditer(s):
            base = env.get(m.group(1))
            if base:
                out.append((os.path.normpath(base + m.group(2)), n, ('mention:$' if said(m) else 'var:$') + m.group(1)))
        for m in re.finditer(r'(?:^|[\s;(&|])"?\$\{?(\w+)\}?"?\s', s):
            v = env.get(m.group(1), '')
            if SCRIPT.search(v) and not said(m):
                out.append((v, n, 'command:$' + m.group(1)))
        # A script copied into a bin folder that the script then puts first on PATH shadows a command.
        c = re.search(r'\bcp "\$(\w+)(/[\w./\-]+)" "[^"]*/bin/(\w+)"', s)
        if c and env.get(c.group(1)):
            out.append((os.path.normpath(env[c.group(1)] + c.group(2)), n, 'path-shadow:' + c.group(3)))
        for m in REL.finditer(s):
            out.append((os.path.normpath(os.path.join(wt, m.group(1))), n, 'mention' if said(m) else 'relative'))
        if re.search(r'\$\(dirname "\$\{BASH_SOURCE\[0\]\}"\)/(\w[\w.\-]*\.sh)', s):
            f = re.search(r'\$\(dirname "\$\{BASH_SOURCE\[0\]\}"\)/(\w[\w.\-]*\.sh)', s).group(1)
            out.append((os.path.join(here, f), n, 'dirname'))
    return out


def entries():
    pom = os.path.join(wt, 'plugins/ModelValidator/checks/pom.xml')
    text = open(pom).read()
    for n, line in enumerate(text.splitlines(), 1):
        m = re.search(r'<executable>\$\{repo\}/(.*?)</executable>', line)
        if m:
            yield os.path.join(wt, m.group(1)), 'plugins/ModelValidator/checks/pom.xml', n, 'exec-maven-plugin'
    wf = '.github/workflows/oracle.yml'
    for p, n, how in refs(os.path.join(wt, wf), open(os.path.join(wt, wf)).read()):
        yield p, wf, n, how


seen = {}
queue = list(entries())
rows = []
while queue:
    p, caller, n, how = queue.pop(0)
    rel = os.path.relpath(p, wt)
    rows.append((rel, caller, n, how))
    if rel in seen or not os.path.isfile(p) or not SCRIPT.search(p):
        continue
    seen[rel] = True
    for q, m, h in refs(p, open(p, errors='replace').read()):
        if os.path.normpath(q) != os.path.normpath(p) and (SCRIPT.search(q) or h.startswith('path-shadow')) and not h.startswith('mention'):
            queue.append((q, rel, m, h))

for r in sorted(set(rows)):
    print('\t'.join(map(str, r)))
