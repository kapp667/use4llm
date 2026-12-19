#!/usr/bin/env python3
"""Closure of the TLA+ plugin zone's CI scripts.
Usage: closure.py <worktree> > closure.txt
Starts from the exec executions of plugins/TlaPlugin/checks/pom.xml and from tla-ci.sh (the
tla-prototype job), resolves shell variables assigned from $here/$repo/BASH_SOURCE, and follows
every reference to a .sh/.py file or an executable in the repository. Prints
`<path>\t<caller>:<line>\t<zone>` once per (path, caller). Scripts outside the zone are listed
and not followed."""
import os, re, sys, xml.etree.ElementTree as ET

wt = os.path.abspath(sys.argv[1])
ZONE_PREFIXES = ("plugins/TlaPlugin/", "prototypes/use-to-tla/", "ci/plugin-skills.sh",
                 ".claude/skills/verify-tla-plugin", ".claude/skills/tla-reference/", "p2p/tla-plugin/")
REF = re.compile(r'''["']?((?:\$\{?\w+\}?|\.\.?|[\w.-]+)?(?:/[\w.+-]+)*/?[\w.+-]+\.(?:sh|py))\b|(\$\{?\w+\}?/[\w./+-]*(?:forklock|gate|ci))\b''')
ASSIGN = re.compile(r'''^\s*(?:local\s+|export\s+)?(\w+)=("([^"]*)"|\$\(cd "([^"]*)"[^)]*\)|([^\s;]+))''')


def zone(rel):
    return "tla" if rel.startswith(ZONE_PREFIXES) else "other"


def resolve(token, env, sdir):
    import glob
    t = token.strip('"\'')
    for k, g in env.items():
        if "*" in g and ("$" + k) in t:
            hits = [resolve(t.replace("${" + k + "}", h).replace("$" + k, h), env, sdir) for h in sorted(glob.glob(g))]
            return [h for hs in hits if hs for h in (hs if isinstance(hs, list) else [hs])] or None
    for _ in range(5):
        t = re.sub(r'\$\{?(\w+)\}?', lambda m: env.get(m.group(1), m.group(0)), t)
    if "$" in t:
        return None
    p = os.path.normpath(t if os.path.isabs(t) else os.path.join(sdir, t))
    return [p] if os.path.isfile(p) and p.startswith(wt + "/") else None


def refs(path):
    sdir = os.path.dirname(path)
    env = {"here": sdir, "BASH_SOURCE[0]": path}
    out = []
    for n, line in enumerate(open(path, errors="replace"), 1):
        s = line.split("#", 1)[0] if path.endswith(".sh") and not line.lstrip().startswith("#!") else line
        s = s.replace('$(dirname "${BASH_SOURCE[0]}")', sdir).replace('$(dirname "$0")', sdir)
        if path.endswith(".sh"):
            for m in re.finditer(r'(\w+)=("[^"]*"|\$\(cd "[^"]*"[^)]*\)|[^\s;]+)', s):
                v = m.group(2)
                c = re.match(r'\$\(cd "([^"]*)"', v)
                v = c.group(1) if c else v.strip('"')
                v = v.replace('$(dirname "${BASH_SOURCE[0]}")', sdir).replace('$(dirname "$0")', sdir)
                for _ in range(5):
                    v = re.sub(r'\$\{?(\w+)\}?', lambda mm: env.get(mm.group(1), mm.group(0)), v)
                if "$" not in v and "(" not in v:
                    env[m.group(1)] = os.path.normpath(os.path.join(sdir, v)) if "/" in v else v
        elif path.endswith(".py") and line.lstrip().startswith("#"):
            continue
        fm = re.search(r'for (\w+) in ("?\$\w+"?[^;]*\*[^;]*);', s)
        if fm:
            g = fm.group(2).replace('"', '')
            for _ in range(3):
                g = re.sub(r'\$\{?(\w+)\}?', lambda mm: env.get(mm.group(1), mm.group(0)), g)
            env[fm.group(1)] = g
        for m in REF.finditer(s):
            tok = m.group(1) or m.group(2)
            p = resolve(tok, env, sdir)
            if p is None and path.endswith(".py"):  # Python: names joined to the script's folder
                p = resolve(os.path.basename(tok), env, sdir)
            if p is None:  # a repo-relative suffix: a Path join in Python, or a copy of the repo in a work dir
                parts = tok.strip('"\'').split("/")
                for i in range(0, len(parts)):
                    c = os.path.join(wt, *parts[i:])
                    if "$" not in "/".join(parts[i:]) and os.path.isfile(c) and len(parts[i:]) > 1:
                        p = [c]
                        break
            for q in p or []:
                if q != path:
                    out.append((q, n))
    return out


def entries():
    pom = os.path.join(wt, "plugins/TlaPlugin/checks/pom.xml")
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    for ex in ET.parse(pom).getroot().iterfind(".//m:execution", ns):
        e = ex.find(".//m:executable", ns)
        if e is not None:
            p = e.text.replace("${repo}", wt)
            yield (os.path.normpath(p) if "/" in p else p), "plugins/TlaPlugin/checks/pom.xml#" + ex.find("m:id", ns).text
    yield os.path.join(wt, "prototypes/use-to-tla/ci/tla-ci.sh"), ".github/workflows/pr.yml#tla-prototype"


seen, queue = set(), []
for p, caller in entries():
    rel = os.path.relpath(p, wt) if os.path.isabs(p) else p
    print(f"{rel}\t{caller}\t{zone(rel) if os.path.isabs(p) else 'system'}")
    if os.path.isabs(p):
        queue.append(p)
while queue:
    p = queue.pop(0)
    if p in seen:
        continue
    seen.add(p)
    for q, n in refs(p):
        rel = os.path.relpath(q, wt)
        key = (rel, os.path.relpath(p, wt))
        if key in seen:
            continue
        seen.add(key)
        print(f"{rel}\t{os.path.relpath(p, wt)}:{n}\t{zone(rel)}")
        if zone(rel) == "tla" and q.endswith((".sh", ".py")) or os.access(q, os.X_OK) and zone(rel) == "tla":
            queue.append(q)
