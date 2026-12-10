"""Unit U9b: the schedules USE runs and the states of USE, the generated spec and the judge.
Usage: python3 -I project.py cmds <case> <out file>  writes one USE command file that runs every
           interleaving of the step commands of the case's two processes, as many per process as
           its body and procedures have labels: each interleaving starts from reset and the init
           operation, and lists the processes and queries the lock after each step. A blocked step
           changes nothing, so the prefixes of the interleavings reach every state.
       python3 -I project.py use <case> <USE transcript>    the states USE printed
       python3 -I project.py tlc <case> <state graph dump>  every state of a TLC graph, generated or judge
       add "nolocal" after tlc to leave the frames out, as USE does not show them.
A state is the comparison rule of the U9b spec: the lock's attributes, then for each process its pc,
the procedure on top of its stack ("-" for none) and the frame of add while add is open (k, and t
once Read assigned it, at Write). Each prints the distinct states, sorted, separated by spaces."""
import itertools, re, sys

# case: (lock attributes, steps per process)
CASES = {"proc": (("n", "free"), 7), "procrace": (("n",), 3)}
PROCS = ("Inc1", "Inc2")


def norm(v):
    v = v.strip().strip('"')
    v = re.sub(r"^\w+::", "", v)  # Lock::add -> add, as PlusCal names the procedure
    return {"TRUE": "true", "FALSE": "false", "done": "Done", "Undef": "-"}.get(v, v)


def show(states):
    print(" ".join(",".join(t) for t in sorted(states)))


def proc(pc, top, k, t, nolocal):
    if nolocal or top != "add":
        return (pc, top)
    return (pc, top, k, t if pc == "Write" else "-")


kind, case = sys.argv[1], sys.argv[2]
attrs, length = CASES[case]
query = "?Tuple{%s}" % ", ".join("%s = Lock.allInstances()->any(true).%s" % (a, a) for a in attrs)
if kind == "cmds":
    n = 0
    with open(sys.argv[3], "w", newline="\n") as f:
        for ones in itertools.combinations(range(2 * length), length):
            n += 1
            f.write("reset\n!create w : World\n!w.setup()\nstep\n%s\n" % query)
            for i in range(2 * length):
                f.write("step %s\nstep\n%s\n" % (PROCS[0] if i in ones else PROCS[1], query))
    print(n)
elif kind == "use":
    states, pcs = set(), {}
    for line in open(sys.argv[3]):
        m = re.match(r"Process (\w+) (?:at label (\w+)|blocked at await .*?|is done)((?: in \w+::\w+)*)\.$", line.strip())
        if m and not line.startswith("Error"):
            tops = re.findall(r" in \w+::(\w+)", m.group(3))
            label = m.group(2) or ("Acq" if "blocked" in line else "Done")  # a blocked process waits at the label of its step
            pcs[m.group(1)] = (label, tops[0] if tops else "-")
        m = re.match(r"-> Tuple\{(.*)\} :", line)
        if m:
            vals = dict(kv.split("=", 1) for kv in m.group(1).split(","))
            states.add(tuple(norm(vals[a]) for a in attrs) + sum((pcs[p] for p in PROCS), ()))
    show(states)
else:
    nolocal = len(sys.argv) > 4 and sys.argv[4] == "nolocal"
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(sys.argv[3]).read())[1:]:
        st = re.search(r"^/\\ st = (.*)$", b, re.M)
        if st:  # generated: the objects' attributes in the line st
            s = st.group(1)

            def fun(key):
                m = re.search(r'"%s" :> \(([^()]*)\)' % re.escape(key), s) or re.search(r'"%s" :> ([^@\]]*)' % re.escape(key), s)
                return [x.split(":>", 1)[1].strip() for x in m.group(1).split("@@")] if m else None
            if fun("Inc::pc") is None:
                continue
            vals = tuple(norm(fun("Lock::" + a)[0]) for a in attrs)
            tops = [norm(re.search(r'procedure \|-> "([^"]*)"', x).group(1)) if "procedure" in x else "-" for x in fun("Inc::stack")]
            row = [proc(norm(pc), top, norm(k), norm(t), nolocal) for pc, top, k, t in
                   zip(fun("Inc::pc"), tops, fun("Inc::Lock_add_k"), fun("Inc::Lock_add_t"))]
        else:  # judge: pc, stack, k and t are functions of "p1" and "p2"
            var = {m.group(1): m.group(2) for m in re.finditer(r"^/\\ (\w+) = (.*?)(?=^/\\ |\Z)", b, re.M | re.S)}
            vals = tuple(norm(var[a]) for a in attrs)
            row = []
            for p, q in (("p1", "p2"), ("p2", None)):
                at = lambda v: norm(re.search(r"%s \|-> ([^,\]\s]+)" % p, var[v]).group(1))
                seg = var["stack"].split(p + " |->", 1)[1]
                seg = seg.split(q + " |->", 1)[0] if q else seg
                top = re.search(r'procedure \|->\s*"(\w+)"', seg)
                row.append(proc(at("pc"), top.group(1) if top else "-", at("k"), at("t"), nolocal))
        states.add(vals + sum(row, ()))
    show(states)
