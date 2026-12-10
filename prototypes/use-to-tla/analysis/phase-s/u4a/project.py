"""Unit U4a: the schedules USE runs and the states of USE, the generated spec and the judge Choice.tla.
Usage: python3 -I project.py cmds <out file>   writes one USE command file that runs every sequence
           of two steps, each `step w c1 c2` with w a worker and c1, c2 in {1, 2} (the either branch
           and the with element), from reset and the init operation, listing the processes and
           querying the pool after each step. Two steps end both workers, so the sequences reach
           every state; a choice that disables the step leaves the state as it was.
       python3 -I project.py use <USE transcript>      the states USE printed
       python3 -I project.py tlc <state graph dump>    every state of a TLC graph, generated or judge
A state prints as x, held, then pc of each worker in order. Each prints the distinct states,
sorted, separated by spaces."""
import itertools, re, sys


def norm(v):
    v = v.strip().strip('"')
    return {"done": "Done"}.get(v, v)


def nset(v):
    """A set of integers as {a;b}, from USE's Set{1,2} or TLC's {1, 2}."""
    return "{" + ";".join(sorted(x.strip() for x in re.sub(r"^Set", "", v.strip()).strip("{}").split(",") if x.strip())) + "}"


def show(states):
    print(" ".join(",".join(t) for t in sorted(states)))


def fun(text, key):
    m = re.search(r'"%s" :> \(([^()]*)\)' % re.escape(key), text)
    return [norm(x.split(":>")[1]) for x in m.group(1).split("@@")] if m else None


query = "?Tuple{x = Pool.allInstances()->any(true).x, held = Pool.allInstances()->any(true).held}"
kind = sys.argv[1]
if kind == "cmds":
    steps = ["step Worker%d %d %d" % (w, a, b) for w in (1, 2) for a in (1, 2) for b in (1, 2)]
    with open(sys.argv[2], "w", newline="\n") as f:
        for p in itertools.product(steps, repeat=2):
            f.write("reset\n!create w : World\n!w.setup()\nstep\n%s\n" % query)
            for a in p:
                f.write("%s\nstep\n%s\n" % (a, query))
    print(len(steps) ** 2)
elif kind == "use":
    states, pcs = set(), {}
    for line in open(sys.argv[2]):
        m = re.match(r"Process (\w+) (?:at label (\w+)|(is done))\.", line)
        if m:
            pcs[m.group(1)] = m.group(2) or "Done"
        m = re.match(r"-> Tuple\{x=(-?\d+),held=(Set\{[^}]*\})\} :", line)
        if m:
            states.add((m.group(1), nset(m.group(2))) + tuple(pcs[p] for p in sorted(pcs)))
    show(states)
else:
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(sys.argv[2]).read())[1:]:
        st = re.search(r"^/\\ st = (.*)$", b, re.M)
        if st:  # generated: the pool's attributes and pc in the line st
            s = st.group(1)
            x = re.search(r'"Pool::x" :> \(\w+ :> (-?\d+)\)', s).group(1)
            held = re.search(r'"Pool::held" :> \(\w+ :> (\{[^}]*\})\)', s).group(1)
            pc = fun(s, "Worker::pc")
        else:  # judge
            g = lambda v: re.search(r"^/\\ %s = (.*)$" % v, b, re.M).group(1)
            x, held = g("x"), g("held")
            pc = [norm(p) for p in re.findall(r'"\w+"', g("pc"))]
        states.add((x, nset(held)) + tuple(pc))
    show(states)
