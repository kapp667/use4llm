"""Unit U4b: the schedules USE runs and the states of USE, the generated spec and the judge Pick.tla.
Usage: python3 -I project.py cmds <out file>   writes one USE command file that runs every sequence
           of three steps `step Worker1 c`, c in {1, 2, 3} the with element, from reset and the init
           operation, listing the process, querying the pool and checking the invariants after
           each step.
       python3 -I project.py use <USE transcript> [n]     the states USE printed
       python3 -I project.py tlc <state graph dump> [n]   every state of a TLC graph, generated or judge
A state prints as s, ok, pc, and with the argument n also n, the element any picked. Each prints the
distinct states, sorted, separated by spaces. Undefined prints as U."""
import itertools, re, sys


def norm(v):
    v = v.strip().strip('"')
    return {"done": "Done", "Undefined": "U", "Undef": "U", "null": "U", "TRUE": "true", "FALSE": "false"}.get(v, v)


def nset(v):
    """A set of integers as {a;b}, from USE's Set{1,2} or TLC's {1, 2}."""
    return "{" + ";".join(sorted(x.strip() for x in re.sub(r"^Set", "", v.strip()).strip("{}").split(",") if x.strip())) + "}"


def show(states, with_n):
    print(" ".join(",".join(t if with_n else t[:3]) for t in sorted(states)))


query = "?Tuple{s = Pool.allInstances()->any(true).s, ok = Pool.allInstances()->any(true).ok, n = Pool.allInstances()->any(true).n}"
kind, path = sys.argv[1], sys.argv[2]
with_n = len(sys.argv) > 3
if kind == "cmds":
    steps = ["step Worker1 %d" % c for c in (1, 2, 3)]
    with open(path, "w", newline="\n") as f:
        for p in itertools.product(steps, repeat=3):
            f.write("reset\n!create w : World\n!w.setup()\nstep\n%s\ncheck\n" % query)
            for a in p:
                f.write("%s\nstep\n%s\ncheck\n" % (a, query))
    print(len(steps) ** 3)
elif kind == "use":
    states, pc = set(), None
    for line in open(path):
        m = re.match(r"Process (\w+) (?:at label (\w+)|(is done))\.", line)
        if m:
            pc = m.group(2) or "Done"
        m = re.match(r"-> Tuple\{s=(Set\{[^}]*\}),ok=(\w+),n=(-?\w+)\} :", line)
        if m:
            states.add((nset(m.group(1)), norm(m.group(2)), pc, norm(m.group(3))))
    show(states, with_n)
else:
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(path).read())[1:]:
        st = re.search(r"^/\\ st = (.*)$", b, re.M)
        if st:  # generated: the pool's attributes and the worker's pc in the line st
            t = st.group(1)
            g = lambda a: re.search(r'"%s" :> \(\w+ :> ([^()]*?)\)( @@|\))' % a, t).group(1)
            states.add((nset(g("Pool::s")), norm(g("Pool::ok")), norm(g("Worker::pc")), norm(g("Pool::n"))))
        else:  # judge
            g = lambda v: re.search(r"^/\\ %s = (.*)$" % v, b, re.M).group(1)
            states.add((nset(g("s")), norm(g("ok")), norm(g("pc")), norm(g("n"))))
    show(states, with_n)
