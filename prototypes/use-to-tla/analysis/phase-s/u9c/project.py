"""Unit U9c: the steps USE keeps and refuses under `refines atomic`, and the same steps on the judge.
Usage: python3 -I project.py cmds <case> <out file>   one USE command file that runs every sequence
           of `step` commands of the case's length over the processes Inc1 and Inc2; each sequence
           starts from reset and the init operation, and marks each step, then lists the processes
           and queries the counter after it.
       python3 -I project.py use <case> <USE transcript>  what USE did
       python3 -I project.py tlc <case> <judge dot> <constrained judge dot>  what the judge does:
           the first graph is the PlusCal judge alone, the second the same judge with the action
           constraint [Abs!Next]_absvars, which keeps exactly the steps that refine the atomic spec,
           as USE keeps them.
Each kind prints three lines: the states reached, the steps kept (state>process>state) and the
steps refused (state>process), each sorted and separated by spaces. A state is the counter's
attributes, then pc of p1 and of p2; the local t is not shown, as USE does not show it. Inc1 and
Inc2, in name order, are p1 and p2."""
import itertools, re, sys

# case: (counter attributes, the label of a step blocked at await, steps per schedule)
CASES = {"locked": (("n", "free"), "Acq", 8), "wrong": (("n", "free"), "Acq", 3), "race": (("n", "last"), None, 4)}
NAMES = {"Inc1": "p1", "Inc2": "p2"}


def norm(v):
    v = v.strip().strip('"')
    return {"TRUE": "true", "FALSE": "false", "done": "Done", "Done": "Done", "null": "none", "Undefined": "none"}.get(v, NAMES.get(v, v))


def show(*sets):
    for s in sets:
        print(" ".join(sorted(s)))


kind, case = sys.argv[1], sys.argv[2]
attrs, awaitLabel, length = CASES[case]
query = "?Tuple{%s}" % ", ".join("%s = Counter.allInstances()->any(true).%s" % (a, a) for a in attrs)
if kind == "cmds":
    n = 0
    with open(sys.argv[3], "w", newline="\n") as f:
        for p in itertools.product(["Inc1", "Inc2"], repeat=length):
            n += 1
            f.write("reset\n!create w : World\n!w.setup()\nstep\n%s\n" % query)
            for a in p:
                f.write("?'S %s'\nstep %s\nstep\n%s\n" % (a, a, query))
    print(n)
elif kind == "use":
    states, kept, refused = set(), set(), set()
    pcs, cur, proc, bad = {}, None, None, False
    for line in open(sys.argv[3]):
        m = re.match(r"-> 'S (\w+)' :", line)
        if m:
            proc, bad = NAMES[m.group(1)], False
        if "does not refine atomic" in line:
            bad = True
        m = re.match(r"Process (\w+) (?:at label (\w+)|(blocked at await)|(is done))\.", line)
        if m:
            pcs[m.group(1)] = m.group(2) or (awaitLabel if m.group(3) else "Done")
        m = re.match(r"-> Tuple\{(.*)\} :", line)
        if m:
            vals = dict(kv.split("=", 1) for kv in m.group(1).split(","))
            st = ",".join([norm(vals[a]) for a in attrs] + [pcs[p] for p in sorted(pcs)])
            if proc and bad:
                refused.add(cur + ">" + proc)
            elif proc and st != cur:
                kept.add(cur + ">" + proc + ">" + st)
            states.add(st)
            cur, proc = st, None
    show(states, kept, refused)
else:
    def graph(path):
        nodes, edges = {}, set()
        for line in open(path):
            m = re.match(r'(-?\d+) \[label="((?:[^"\\]|\\.)*)"', line)
            if m:
                d = dict(re.findall(r'/\\\\ (\w+) = (.*?)(?=\\n|$)', m.group(2)))
                pc = re.findall(r'(p\d) \|-> \\"(\w+)\\"', d["pc"])
                nodes[m.group(1)] = ",".join([norm(d[a].replace('\\"', "")) for a in attrs] + [norm(v) for _, v in sorted(pc)])
            m = re.match(r'(-?\d+) -> (-?\d+) \[label="\w+\(\\"(p\d)\\"\)"', line)
            if m:
                edges.add(m.groups())
        return nodes, {(nodes[a], p, nodes[b]) for a, b, p in edges if nodes[a] != nodes[b]}
    _, every = graph(sys.argv[3])
    nodes, kept = graph(sys.argv[4])
    states = set(nodes.values())
    refused = {a + ">" + p for a, p, b in every if a in states and (a, p, b) not in kept}
    show(states, {a + ">" + p + ">" + b for a, p, b in kept}, refused)
