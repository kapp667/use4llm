#!/usr/bin/env python3
"""Build actions.tsv for the TLA+ plugin zone from the CI logs, the local runs and the code.
Usage: actions.py <folder> > actions.tsv   (folder holds wt/, ci-logs/, runs/, closure.txt)
Timings: the two CI runs 48548153004 (warm steps store) and 48555149326 (cold store), parsed from the
job logs' timestamps; local runs from runs/*.log (xtrace EPOCHREALTIME) and trace-step.sh output.
Reads and writes: the strace of a local run when there is one, else the script's own folder and the
paths its code names (labelled `code`)."""
import collections, os, re, sys

top = sys.argv[1]
wt = os.path.join(top, "wt")
CI_TLA = {"48548153004": "ci-logs/job-149157798861.log", "48555149326": "ci-logs/job-149182413090.log"}
CI_MVN = {"48548153004": "ci-logs/job-149157798749.log", "48555149326": "ci-logs/job-149182413058.log"}
TS = re.compile(r'^(\d{4}-\d\d-\d\dT\d\d:\d\d:(\d\d\.\d+))Z ')


def secs(ts):
    h, m, s = ts[11:13], ts[14:16], ts[17:]
    return int(h) * 3600 + int(m) * 60 + float(s)


def tla_steps(log):
    out = {}
    for l in open(os.path.join(top, log), errors="replace"):
        m = re.search(r'PASS (\w+) \((\d+) s\)', l)
        if m:
            out[m.group(1)] = int(m.group(2))
    return out


def mvn_marks(log):
    """Seconds between consecutive markers of the checks module, from the log timestamps."""
    marks, start = [], None
    pat = re.compile(r'Building use-plugin-tla-checks|--- (download|dependency|exec)[^ ]* \((\S+)\)|gate: ([\w-]+) ok|^claims|== (verify-tla-plugin[\w-]*)|PASS verify|Reactor Summary')
    for l in open(os.path.join(top, log), errors="replace"):
        m = TS.match(l)
        body = l[m.end():] if m else l
        p = pat.search(body)
        if m and p and (start or "Building use-plugin-tla-checks" in body):
            start = True
            key = p.group(2) and "mvn:" + p.group(2) or p.group(3) and "gate:" + p.group(3) or p.group(4) and "skill:" + p.group(4) or ("gate:claims" if body.startswith("claims") else body.strip()[:30])
            marks.append((key, secs(m.group(1))))
        if start and "Reactor Summary" in body:
            break
    d = {}
    for (p, t0), (k, t), (_, t2) in zip([("", 0)] + marks, marks, marks[1:] + [("", 0)]):
        # `gate: X ok` marks the end of X; every other marker marks the start of its action.
        d[k] = round(t - t0, 1) if k.startswith("gate:") else round(t2 - t, 1)
    return d


def strace_rw(name):
    p = os.path.join(top, "runs", name + ".strace")
    r, w, x = set(), set(), collections.Counter()
    if not os.path.exists(p):
        return None
    for l in open(p, errors="replace"):
        m = re.search(r'execve\("([^"]+)"', l)
        if m:
            x[os.path.basename(m.group(1))] += 1
            continue
        m = re.search(r'openat\([^"]*"([^"]+)", ([A-Z_|]+)', l)
        if m:
            f = m.group(1)
            f = f.split("/ci-map/tla/")[-1]
            f = re.sub(r'^wt/', '', f)
            (w if re.search(r'O_(WRONLY|RDWR|CREAT)', m.group(2)) else r).add(f)
    return r, w, x


def collapse(paths, n=6):
    dirs = collections.Counter(os.path.dirname(p) or p for p in paths)
    return ",".join(f"{d}/ ({c})" if c > 1 else d for d, c in dirs.most_common(n)) + ("…" if len(dirs) > n else "")


rows = []
H = "zone script action command reads writes seconds timing_source hidden_deps target target_detail upstream_pom jvm_startup_s evidence".split()
w = mvn_marks(CI_MVN["48548153004"])
c = mvn_marks(CI_MVN["48555149326"])
t1, t2 = tla_steps(CI_TLA["48548153004"]), tla_steps(CI_TLA["48555149326"])
spec = [l.rstrip("\n").split("\t") for l in open(os.path.join(top, "actions-spec.tsv")) if l.strip() and not l.startswith("#")]
for s in spec:
    script, action, command, key, hidden, target, detail, upom, jvm, ev = (s + [""] * 10)[:10]
    secs_, src = "", ""
    if key.startswith("tla:"):
        k = key[4:]
        secs_, src = f"{t1.get(k)}/{t2.get(k)}", "CI log runs 48548153004/48555149326, tla-prototype job, `PASS <step> (N s)` line"
    elif key.startswith("mvn:") or key.startswith("gate:") or key.startswith("skill:"):
        secs_, src = f"{w.get(key)}/{c.get(key)}", "CI log runs 48548153004/48555149326, maven job, timestamp delta to the next marker"
    elif key.startswith("local:"):
        loc = open(os.path.join(top, "runs", "local-times.txt")).read()
        m = re.search(r'^' + re.escape(key[6:]) + r' \S+ ([\d.]+)', loc, re.M)
        secs_, src = (m.group(1) if m else "?"), "local run, trace-step.sh wall time (runs/local-times.txt)"
    rw = strace_rw(key.split(":", 1)[1]) if key.startswith("local:") else None
    if rw:
        reads, writes = collapse(sorted(rw[0])), collapse(sorted(rw[1]))
    else:
        reads = (s[10] if len(s) > 10 else "") or "code: the script's folder and the paths in hidden_deps"
        writes = (s[11] if len(s) > 11 else "") or "code: its out/work dir"
    rows.append(["tla", script, action, command, reads, writes, secs_, src, hidden, target, detail, upom, jvm, ev])
print("\t".join(H))
for r in rows:
    print("\t".join(x.replace("\t", " ") for x in r))
