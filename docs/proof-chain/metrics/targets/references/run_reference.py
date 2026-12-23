"""Run TLC on every reference and faulty version, and compare the results with expected.tsv.

Usage: run_reference.py [--write] [system ...]
TLA_EXAMPLES names the clone of tlaplus/Examples, TLA_TOOLS names tla2tools.jar.
"""
import hashlib, os, re, shutil, subprocess, sys, tempfile, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent
JAR = Path(os.environ.get("TLA_TOOLS", HERE.parent / "tla2tools.jar"))
EXAMPLES = Path(os.environ["TLA_EXAMPLES"])
SYSTEMS = ["elevator", "allocator", "order", "approval", "disruptor", "twophase"]
LIVENESS = {"ClientsWillReturn", "ClientsWillObtain", "InfOftenSatisfied",
            "TemporalInvariant", "PlacedIsSettled", "RequestIsClosed", "Liveliness"}
KEYWORDS = {"CONSTANT": "constant", "CONSTANTS": "constant", "INVARIANT": "invariant",
            "INVARIANTS": "invariant", "PROPERTY": "property", "PROPERTIES": "property",
            "SPECIFICATION": "specification", "CHECK_DEADLOCK": "deadlock"}
VIOLATED = re.compile(r"Invariant \w+ is violated|Action property \w+ is violated"
                      r"|Temporal propert(y|ies) .*(was|were) violated"
                      r"|Property \w+ is violated")


def source(system):
    """Read reference/SOURCE and check that the clone holds the same files."""
    path, files, facts = HERE / system / "reference" / "SOURCE", [], {}
    if not path.exists():
        return files, facts
    for line in path.read_text().splitlines():
        key, *values = line.split("\t")
        if key == "file":
            file = EXAMPLES / values[0]
            if hashlib.sha256(file.read_bytes()).hexdigest() != values[1]:
                sys.exit(f"{system}: {file} differs from the sha256 in SOURCE")
            files.append(file)
        else:
            facts[key] = values[0]
    return files, facts


def sections(cfg):
    found, current = {}, None
    text = re.sub(r"\\\*.*", "", cfg)
    for line in text.splitlines():
        for word in line.split() or [""]:
            if word in KEYWORDS:
                current = KEYWORDS[word]
            elif word:
                found.setdefault(current, []).append(word)
        if current and found.get(current):
            found[current].append("\n")
    return {k: " ".join(v) if k == "constant" else [w for w in v if w != "\n"]
            for k, v in found.items()}


class Runner:
    """One version of one system: its files in a scratch folder, and TLC runs on them."""

    def __init__(self, system, patch=None):
        self.system = system
        files, self.facts = source(system)
        local = HERE / system / "reference"
        self.work = Path(tempfile.mkdtemp(prefix="tlc-", dir=HERE))
        for file in files + [f for f in local.iterdir() if f.suffix in (".tla", ".cfg")]:
            shutil.copy(file, self.work)
        if patch:
            subprocess.run(["patch", "-s", "-p1", "--fuzz=0", "-i", str(patch)], cwd=self.work, check=True)
        own = next(local.glob("*.cfg"), None)
        self.published = Path(self.facts["configuration"]).name if self.facts else None
        self.main = own.name if own else self.published
        self.module = self.facts.get("module") if not own else own.stem
        self.cfg = sections((self.work / self.main).read_text())

    def tlc(self, module, cfg, counts=False):
        """Return (verdict, output). Exit when TLC reaches no verdict."""
        meta = tempfile.mkdtemp(prefix="states-", dir=self.work)
        env = {k: v for k, v in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
        run = Path(meta) / "run.cfg"
        run.write_text(cfg)
        out = subprocess.run(
            ["java", "-XX:+UseParallelGC", "-Xmx2g", "-cp", str(JAR), "tlc2.TLC", "-workers", "1",
             "-noGenerateSpecTE", *(["-coverage", "60"] if counts else []),
             "-metadir", meta, "-config", str(run), module],
            cwd=self.work, env=env, capture_output=True, text=True, timeout=300).stdout
        shutil.rmtree(meta)
        if "Deadlock reached" in out or VIOLATED.search(out):
            return "violated", out
        if "No error has been found" in out and " 0 states left on queue" in out:
            return "holds", out
        sys.exit(f"{self.system}: TLC gave no verdict\n{cfg}\n{out[-3000:]}")

    def check(self, invariants=(), properties=(), fair=False, deadlock=False):
        lines = [f"SPECIFICATION {self.cfg['specification'][0]}" if fair else
                 f"INIT {self.facts.get('init', 'Init')}\nNEXT {self.facts.get('next', 'Next')}"]
        if "constant" in self.cfg:
            lines.append("CONSTANTS\n" + self.cfg["constant"])
        lines.append(f"CHECK_DEADLOCK {str(deadlock).upper()}")
        lines += [f"INVARIANT {n}" for n in invariants] + [f"PROPERTY {n}" for n in properties]
        return self.tlc(self.module, "\n".join(lines) + "\n", counts=not (invariants or properties))

    def close(self):
        shutil.rmtree(self.work)


def totals(out):
    generated, distinct = re.findall(
        r"(\d+) states generated, (\d+) distinct states found, 0 states left", out)[-1]
    return {"distinct": distinct, "generated": generated}


def graph(out):
    """Counts of a run without temporal properties. TLC adds the evaluations of ENABLED in a
    fairness condition to the count of an action, so the counts of a liveness run are too high."""
    generated, distinct = totals(out)["generated"], totals(out)["distinct"]
    initial = re.search(r"Finished computing initial states: (\d+)", out)[1]
    last, actions = out[out.rindex("The coverage statistics at"):], {}
    for name, taken in re.findall(r"^<(\w+) line [^>]*>: \d+:(\d+)", last, re.M):
        actions[name] = actions.get(name, 0) + int(taken)
    steps = {n: c for n, c in actions.items() if not n.endswith("Init")}
    if sum(steps.values()) + int(initial) != int(generated):
        sys.exit(f"the action counts do not add up to {generated}: {actions}")
    return [("states", "distinct", distinct), ("states", "generated", generated),
            ("states", "initial", initial)] + [
            ("action", n, str(c)) for n, c in sorted(steps.items())]


def measure(system, version):
    begin = time.time()
    try:
        return rows_of(system, version)
    finally:
        print(f"  {system} {version}: {time.time() - begin:.0f} s", file=sys.stderr)


def rows_of(system, version):
    patch = HERE / system / "faulty" / "faulty.patch" if version == "faulty" else None
    r = Runner(system, patch)
    try:
        invariants, properties = r.cfg.get("invariant", []), r.cfg.get("property", [])
        live = [p for p in properties if p in LIVENESS]
        safe = [p for p in properties if p not in LIVENESS]
        if version == "unfair":
            return [("verdict", p, r.check(properties=[p])[0]) for p in live]
        rows, all_hold = [], False
        if version == "reference" and r.published:
            verdict, out = r.tlc(r.facts["module"], (r.work / r.published).read_text())
            measured = totals(out)
            if verdict != "holds" or any(measured[k] != r.facts[k] for k in measured):
                sys.exit(f"{system}: the published configuration gives {verdict} {measured}")
            rows.append(("published", "distinct", measured["distinct"]))
            all_hold = r.main == r.published
        deadlock, out = r.check(deadlock=True)
        rows += graph(out if deadlock == "holds" else r.check()[1])
        rows.append(("verdict", "NoDeadlock", deadlock))
        for group in ({"invariants": invariants}, {"properties": safe}, {"properties": live, "fair": True}):
            names = group.get("invariants") or group.get("properties") or []
            if not names or all_hold or r.check(**group)[0] == "holds":
                rows += [("verdict", n, "holds") for n in names]
            else:
                kind = next(iter(group))
                rows += [("verdict", n, r.check(**{**group, kind: [n]})[0]) for n in names]
        return rows
    finally:
        r.close()


def main():
    args = sys.argv[1:]
    write = "--write" in args
    systems = [a for a in args if a != "--write"] or SYSTEMS
    versions, begin, failed = ("reference", "faulty", "unfair"), time.time(), False
    with ThreadPoolExecutor(2) as pool:
        jobs = {(s, v): pool.submit(measure, s, v) for s in systems for v in versions}
        for system in systems:
            got = "version\tkind\tname\tvalue\n" + "".join(
                "\t".join((v, *row)) + "\n" for v in versions for row in jobs[system, v].result())
            path = HERE / system / "expected.tsv"
            if write:
                path.write_text(got)
            want = path.read_text() if path.exists() else ""
            failed |= got != want
            print(f"{'OK  ' if got == want else 'FAIL'} {system}", flush=True)
            for line in sorted(set(want.splitlines()) ^ set(got.splitlines())):
                print("   ", "expected" if line in want.splitlines() else "measured", line)
    print(f"{'FAIL' if failed else 'PASS'} in {time.time() - begin:.0f} s")
    sys.exit(1 if failed else 0)


main()
