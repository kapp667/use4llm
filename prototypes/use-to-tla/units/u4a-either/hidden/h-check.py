import subprocess, sys, re, os

jar, home, hd = sys.argv[1:4]
res = []


def run(cmds, model='h-box.use'):
    f = '/tmp/h-cmd.cmd'
    open(f, 'w').write('\n'.join(cmds) + '\n')
    p = subprocess.run(['java', '-jar', jar, '-H=' + home, '-nogui', '-nr', os.path.join(hd, model), f],
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, stdin=subprocess.DEVNULL, timeout=300)
    out = [l for l in p.stdout.split('\n') if 'Picked up JAVA_TOOL_OPTIONS' not in l]
    d = {}
    cur = None
    for l in out:
        m = re.match(r'^\S+\.cmd> (.*)$', l)
        if m:
            cur = m.group(1)
            d.setdefault(cur, [])
            continue
        if cur is not None:
            d[cur].append(l)
    return d, '\n'.join(out)


def case(name, ok, info=''):
    print(('PASS ' if ok else 'FAIL ') + name + ('' if ok else ' | ' + info.replace('\n', ' / ')[-500:]))
    res.append(bool(ok))


def has(d, k, s):
    return any(s in l for l in d.get(k, []))


def order(d, k):
    t = ''.join(d.get(k, [])).split('->')[-1].split(':')[0]
    return re.findall(r'\d+', t)


# nested either and with; the set order is read from the shell itself
setup = ['!create b : Box', '!b.n := 0', '!b.log := 0', '!b.s := Set{5, 7, 9}']
d, raw = run(setup + ['?b.s', 'step b', 'step b 2', 'step b 2 2 1', '?b.n', '?b.log'])
o = order(d, '?b.s')
case('nested-either-asks-for-choices', has(d, 'step b', 'needs a choice') and has(d, 'step b 2', 'needs a choice'), raw)
case('nested-either-and-with-run',
     has(d, 'step b 2 2 1', 'is done') and has(d, '?b.n', '-> 3 : Integer') and bool(o)
     and has(d, '?b.log', '-> ' + o[0] + ' : Integer'), raw)
d, raw = run(setup + ['?b.s', 'step b 1 3', '?b.n', '?b.log'])
o = order(d, '?b.s')
case('last-element-of-with', bool(o) and has(d, '?b.n', '-> 1 : Integer')
     and has(d, '?b.log', '-> ' + o[-1] + ' : Integer'), raw)
# a false await in a with body disables that element and undoes the step
g = ['!create g : Gate', '!g.log := 0', '!g.s := Set{5, 7}']
d, raw = run(g + ['?g.s'])
og = order(d, '?g.s')
i5 = og.index('5') + 1 if '5' in og else 1
i7 = og.index('7') + 1 if '7' in og else 2
d, raw = run(g + ['step g %d' % i5, '?g.log', 'step g %d' % i7, '?g.log'])
case('false-await-in-with-disables-and-undoes',
     has(d, 'step g %d' % i5, 'is false') and d.get('?g.log', [''])[0].startswith('-> 0'), raw)
case('true-await-in-with-runs',
     has(d, 'step g %d' % i7, 'is done') and d.get('?g.log', ['', ''])[-1].startswith('-> 7'), raw)
d, raw = run(['!create g : Gate', '!g.log := 0', '!g.s := Set{}', 'step g', 'step g 1', '?g.log'])
case('empty-with-range-disabled',
     has(d, 'step g', 'empty') and has(d, 'step g 1', 'empty') and has(d, '?g.log', '-> 0 : Integer'), raw)
# control: a process without choices steps as before
d, raw = run(['!create q : Plain', '!q.n := 0', 'step q', '?q.n', 'step q', '?q.n', 'step'], 'h-plain.use')
case('control-plain-process-step', has(d, '?q.n', '-> 1 : Integer') and has(d, 'step', 'is done'), raw)
sys.exit(0 if all(res) else 1)
