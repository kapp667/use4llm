"""Run the TLA+ plugin with `tla -check` on each shipped USE example that has operations.

Usage: python3 -I corpus_steps.py REPO USE_HOME WORK METRICS_DIR TLA2TOOLS_JAR > corpus-steps.txt

Each model gets `@tla(objects="1")` before each class, as live_acceptance.py does, and
`@tla(step="call")` before each operation whose body starts with `begin`. steps= is the number of
operations annotated. The status is refused, pass (exit 0 under -q) or other.
"""
import os, re, subprocess, sys, collections
sys.path.insert(0, sys.argv[4])
import use_corpus as u, live_acceptance as la
repo, home, work, _, jar = sys.argv[1:6]
OPHEAD = re.compile(r"^(\s*)(\w+\s*\([^)]*\)\s*(:\s*[\w(),\s]+?)?)\s*(\n\s*)?(begin)\b", re.M)
res = collections.Counter(); codes = collections.Counter()
for m in la.models(repo):
    text = open(os.path.join(repo, m), encoding="utf-8", errors="ignore").read()
    text = la.CLASS.sub(lambda g: f'{g.group(1)}@tla(objects="1")\n{g.group(1)}{g.group(2)}', text)
    text, nops = OPHEAD.subn(lambda g: f'{g.group(1)}@tla(step="call")\n{g.group(0)}', text)
    d = os.path.join(work, m.replace("/", "__")); os.makedirs(d, exist_ok=True)
    src = os.path.join(d, os.path.basename(m)); open(src, "w").write(text)
    open(os.path.join(d, "cmds.cmd"), "w").write(f"tla -check -tlc {jar} out\n")
    def use(*f):
        return subprocess.run(["java", f"-Djava.util.prefs.userRoot={d}", f"-Djava.io.tmpdir={d}", "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}", "-nogui", "-nr", *f, src, "cmds.cmd"], cwd=d, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=300)
    try:
        p = use(); q = use("-q")
    except subprocess.TimeoutExpired:
        print(f"{m}\t{nops}\ttimeout"); continue
    out = p.stdout + p.stderr
    c = sorted(set(la.REFUSAL.findall(out)))
    st = "refused" if c else ("pass" if q.returncode == 0 else "other")
    res[st] += 1
    for x in c: codes[x] += 1
    print(f"{m.split('/')[-1]}\tsteps={nops}\t{st}\texit={q.returncode}\t{','.join(c)}", flush=True)
print(res); print(codes.most_common())
