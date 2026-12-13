#!/usr/bin/env python3
"""Compare the Bazel build of one module with its Maven baseline (tools/maven_baseline.sh).

Usage: parity.py <baseline dir> <effective-pom.xml> <artifactId> [keep.tsv]
Compares the compile and test classpaths as sets of group:artifact[:classifier]:version (from the
--classpath of the Javac actions, read with bazel aquery), the test cases run with their verdicts
(Surefire and Failsafe XML against bazel-testlogs), and the jar's entries. Prints PARITY OK, or each
difference. A difference listed in keep.tsv (kind, item, reason) is printed as kept.
The bazel command is $BAZEL (default: bazel).
"""
import glob, json, os, re, shlex, subprocess, sys, xml.etree.ElementTree as ET

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_bazel import Gen  # noqa: E402

base, pom, top = sys.argv[1:4]
keep = {}
if len(sys.argv) > 4:
    for line in open(sys.argv[4]):
        if line.strip() and not line.startswith('#'):
            k, item, reason = line.rstrip('\n').split('\t')
            keep[(k, item)] = reason
gen = Gen(pom, top)
m = gen.mods[top]
root = gen.root
bazel = shlex.split(os.environ.get('BAZEL', 'bazel'))
mods_by_dir = {o.dir: o for o in gen.mods.values()}
out = os.path.join(base, os.path.basename(m.dir))


def maven_cp(scopes):
    s = set()
    for line in open(os.path.join(out, 'deps-list.txt')):
        p = line.split(' -- ')[0].strip().split(':')
        if len(p) >= 5 and p[-1] in scopes:
            g, a, v = p[0], p[1], p[-2]
            cl = p[3] if len(p) == 6 else ''
            s.add(':'.join([g, a] + ([cl] if cl else []) + [v]))
    return s


def jar_coord(path):
    """A classpath entry of the Javac action, as Maven coordinates, or None for this module itself."""
    mm = re.search(r'use_maven/(?:v1/https?/[^/]+/maven2/)?(.+)/([^/]+)/([^/]+)/([^/]+)\.jar$', path)
    if mm:
        g, a, v, f = mm.group(1).replace('/', '.'), mm.group(2), mm.group(3), mm.group(4)
        f = re.sub(r'^(processed_|header_)', '', f)
        cl = f[len(f'{a}-{v}'):].lstrip('-')
        return ':'.join([g, a] + ([cl] if cl else []) + [v])
    for d, o in sorted(mods_by_dir.items(), key=lambda x: -len(x[0])):
        if f'/bin/{d}/' in path:
            return None if o is m else f'{o.g}:{o.a}:{o.v}'
    return 'UNMAPPED ' + path


def bazel_cp(target):
    q = subprocess.run(bazel + ['aquery', f'mnemonic("Javac", {target})', '--output=jsonproto'],
                       cwd=root, capture_output=True, text=True)
    if q.returncode:
        return {'AQUERY FAILED: ' + q.stderr.strip().splitlines()[-1]}
    acts = json.loads(q.stdout).get('actions', [])
    args = acts[0]['arguments']
    cp = args[args.index('--classpath') + 1:]
    cp = cp[:next((i for i, a in enumerate(cp) if a.startswith('--')), len(cp))]
    return {c for c in map(jar_coord, cp) if c}


def maven_tests():
    t = {}
    for f in glob.glob(os.path.join(out, '*-reports', 'TEST-*.xml')):
        for tc in ET.parse(f).getroot().iter('testcase'):
            t[(tc.get('classname'), norm(tc.get('name')))] = verdict(tc)
    return t


def bazel_tests():
    t = {}
    for f in glob.glob(os.path.join(root, 'bazel-testlogs', m.dir, '*', 'test.xml')):
        for tc in ET.parse(f).getroot().iter('testcase'):
            t[(tc.get('classname'), norm(tc.get('name')))] = verdict(tc)
    return t


def norm(name):
    return re.sub(r'\(\)$', '', name or '')


def verdict(tc):
    for k in ('failure', 'error', 'skipped'):
        if tc.find(k) is not None:
            return k
    return 'pass'


def jar_entries():
    exp = {e.strip() for e in open(os.path.join(out, m.final + '.jar.entries')) if not e.strip().endswith('/')}
    j = os.path.join(root, 'bazel-bin', m.dir, m.final + '.jar')
    if not os.path.exists(j):
        return exp, {'JAR NOT BUILT'}
    got = set(subprocess.run(['unzip', '-Z1', j], capture_output=True, text=True).stdout.split())
    return exp, {e for e in got if not e.endswith('/')}


diffs, kept = [], []


def compare(kind, exp, got):
    for item in sorted(exp - got):
        (kept if (kind, '-' + item) in keep else diffs).append(f'{kind}: only in Maven: {item}' +
                                                               (f'  [kept: {keep.get((kind, "-" + item))}]' if (kind, '-' + item) in keep else ''))
    for item in sorted(got - exp):
        (kept if (kind, '+' + item) in keep else diffs).append(f'{kind}: only in Bazel: {item}' +
                                                               (f'  [kept: {keep.get((kind, "+" + item))}]' if (kind, '+' + item) in keep else ''))


compare('compile-classpath', maven_cp({'compile', 'provided', 'system'}), bazel_cp(f'//{m.dir}:{m.a}'))
compare('test-classpath', maven_cp({'compile', 'provided', 'system', 'runtime', 'test'}), bazel_cp(f'//{m.dir}:{m.a}_tests'))
mt, bt = maven_tests(), bazel_tests()
compare('test-case', {f'{c}#{n}' for c, n in mt}, {f'{c}#{n}' for c, n in bt})
compare('test-verdict', {f'{c}#{n}={v}' for (c, n), v in mt.items() if (c, n) in bt},
        {f'{c}#{n}={v}' for (c, n), v in bt.items() if (c, n) in mt})
compare('jar-entry', *jar_entries())
print(f'maven: {len(mt)} test cases; bazel: {len(bt)} test cases')
for k in kept:
    print(k)
for d in diffs:
    print(d)
print('PARITY OK' if not diffs else f'PARITY FAILED: {len(diffs)} differences')
sys.exit(1 if diffs else 0)
