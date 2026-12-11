#!/usr/bin/env python3
"""Checks that the TLA+ the plugin generates for a settings step means what the USE call does.

Usage: python3 -I steps_check.py <USE home> <plugin jar> <tla2tools.jar> [--keep DIR] [--limit N] [--jobs N]
                                   [--store FILE [--always N]]

For every body of the scope and every state of the scope, the USE state after the call is
compared with TLC's successors of the generated action. See SKILL.md for the scope and the verdicts.
With --store, a chunk past the first N bodies whose digest is in FILE is not sent to TLC, and the
digest of every chunk that passes is added to FILE. See SKILL.md, "How the CI selects chunks".
"""
import argparse
import ast
import hashlib
import itertools
import os
import re
import shutil
import subprocess
import sys
import tempfile
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

UNDEF = "U"
EXPRS = ["0", "2", "self.n + 1", "self.n"]
CONDS = ["self.b", "not self.b", "self.n < 2", "self.n.isUndefined()"]
REDUCED = ["self.n := self.n + 1", "self.b := not self.b", "assert self.b", "d := new D", ""]
BRANCHES = ["self.n := self.n + 1", "assert self.b", "d := new D", "insert (self, d) into CD", ""]
SEQ = ["self.n := 0", "self.n := self.n + 1", "self.b := not self.b", "assert self.n < 2", "d := new D",
       "insert (self, d) into CD", "assert self.b"]
IF_CONDS = ["self.b", "self.n < 2"]
TAILS = ["self.n := 2", "insert (self, d) into CD"]
CHUNK = 20


def atoms():
    out = [f"self.n := {e}" for e in EXPRS] + [f"self.b := {f}" for f in CONDS]
    out += [f"assert {f}" for f in CONDS] + ["d := new D", "insert (self, d) into CD"]
    return out


def bodies():
    """The scope: a list of (statements text, precondition or None)."""
    a = atoms()
    single = [*a, ""]
    for c, x, y in itertools.product(IF_CONDS, BRANCHES, BRANCHES):
        single.append(f"if {c} then {x} else {y} end")
    out = [(s, p) for s in single for p in (None, "self.n < 2")]
    out += [(f"{x}; {y}", None) for x in SEQ for y in SEQ]
    for c, x, y, t in itertools.product(IF_CONDS, BRANCHES, BRANCHES, TAILS):
        out.append((f"if {c} then {x} else {y} end; {t}", None))
    return out


def uses_d(body):
    return re.search(r"\bd\b", body) is not None


def states(with_d=True):
    """Every state: (n, b, number of D objects, linked). A body that never names d starts from empty D only."""
    return [(n, b, d, link) for n in (0, 1, 2, UNDEF) for b in ("T", "F", UNDEF)
            for d, link in (((0, 0), (1, 0), (1, 1)) if with_d else ((0, 0),))]


def model_text(name, chunk):
    ops = []
    for i, (body, pre) in chunk:
        decl = "    declare d : D;\n" if uses_d(body) else ""
        text = f"  @tla(step=\"call\")\n  op{i}()\n  begin\n{decl}    {body}\n  end\n"
        if pre:
            text += f"  pre lim: {pre}\n"
        ops.append(text)
    return (f"@tla(domain_Integer=\"0..3\")\nmodel {name}\n\n@tla(objects=\"1\", step=\"new\")\nclass C\n"
            "attributes\n  n : Integer\n  b : Boolean\noperations\n" + "".join(ops) +
            "end\n\n@tla(objects=\"1\", step=\"new\")\nclass D\nend\n\n"
            "association CD between\n  C [*] role c\n  D [0..1] role d\nend\n")


def setup_cmds(state):
    n, b, d, link = state
    out = ["!new C('c')"]
    if n != UNDEF:
        out.append(f"!c.n := {n}")
    if b != UNDEF:
        out.append(f"!c.b := {'true' if b == 'T' else 'false'}")
    if d:
        out.append("!new D('d')")
    if link:
        out.append("!insert (c, d) into CD")
    return out


def use_cmds(chunk, pres):
    chunk_bodies = {i: body for i, (body, _) in chunk}
    out = ["tla out"]
    for i, _ in chunk:
        for si, st in enumerate(states(uses_d(chunk_bodies[i]))):
            out.append(f"?'M {i} {si}'")
            out += setup_cmds(st)
            if not pres[i] or st[0] in (0, 1):
                out.append(f"!c.op{i}()")
            out += ["?c.n", "?c.b", "?D.allInstances()->size()", "?c.d->size()", "reset"]
    out.append("?'M end'")
    return "\n".join(out) + "\n"


def val(text):
    m = re.match(r"-> (.*?) : \w+", text)
    return m.group(1) if m else text


def parse_use(transcript, chunk, pres):
    bodies_by_op = {i: body for i, (body, _) in chunk}
    """Maps (op, state index) to ('ok', state), ('refused',), ('assert', text) or ('error', text)."""
    result = {}
    blocks = {}
    key = None
    for raw in transcript.splitlines():
        line = re.sub(r"^(use> )+", "", raw.rstrip())
        m = re.match(r"-> 'M (\d+|end)(?: (\d+))?' : String", line)
        if m:
            key = None if m.group(1) == "end" else (int(m.group(1)), int(m.group(2)))
            if key:
                blocks[key] = []
            continue
        if key is not None and line:
            blocks[key].append(line)
    for (i, si), lines in blocks.items():
        if pres[i] and states(uses_d(bodies_by_op[i]))[si][0] not in (0, 1):
            result[(i, si)] = ("refused",)
            continue
        errors = [x for x in lines if x.startswith(("Error:", "[Error]"))]
        values = [x for x in lines if x.startswith(("-> ", "Could not"))]
        if len(values) != 4:
            result[(i, si)] = ("error", "unreadable: " + " | ".join(lines))
            continue
        n, b, d, link = (val(x) for x in values)
        n = UNDEF if n == "null" else int(n)
        b = UNDEF if b == "null" else ("T" if b == "true" else "F")
        if errors:
            m = re.search(r"Assertion `(.*)' is (false|undefined)", errors[0])
            result[(i, si)] = ("assert", m.group(1)) if m else ("error", errors[0])
        elif "Could not" in values[3]:
            result[(i, si)] = ("ok", (n, b, int(d), "multi"))
        else:
            result[(i, si)] = ("ok", (n, b, int(d), int(link)))
    return result


def tla_state(s):
    n, b, d, link = s
    nv = "Undef" if n == UNDEF else str(n)
    bv = "Undef" if b == UNDEF else ("TRUE" if b == "T" else "FALSE")
    dv = "{D_1}" if d else "{}"
    lv = "{<<C_1, D_1>>}" if link else "{}"
    return f"St({nv}, {bv}, {dv}, {lv})"


def judge_module(chunkname, action, sts):
    init = " \\/ ".join(tla_state(s) for s in sts) if sts else "FALSE"
    return (f"---- MODULE J ----\nEXTENDS {chunkname}\n"
            "St(nv, bv, dv, lv) == (C = {C_1}) /\\ (D = dv) /\\ (C_n = [o \\in {C_1} |-> nv]) /\\ "
            "(C_b = [o \\in {C_1} |-> bv]) /\\ (CD = lv)\n"
            f"VARIABLE k\nInitJ == (k = 0) /\\ ({init})\n"
            f"SpecJ == InitJ /\\ [][(k = 0) /\\ (k' = 1) /\\ {action}]_<<vars, k>>\n====\n")


def read_tla_state(label):
    n = re.search(r"C_n = \(C_1 :> (\w+)\)", label).group(1)
    b = re.search(r"C_b = \(C_1 :> (\w+)\)", label).group(1)
    d = re.search(r"/\\\\ D = \{(.*?)\}", label).group(1)
    link = re.search(r"CD = \{(.*?)\}(?:\\n|$)", label).group(1)
    return (UNDEF if n == "Undef" else int(n), UNDEF if b == "Undef" else ("T" if b == "TRUE" else "F"),
            0 if not d else 1, 0 if not link else (1 if link == "<<C_1, D_1>>" else "other:" + link))


def read_dot(text):
    labels = {m.group(1): m.group(2) for m in re.finditer(r'^(-?\d+) \[label="(.*?)"', text, re.MULTILINE)}
    succ = {}
    for m in re.finditer(r"^(-?\d+) -> (-?\d+) \[", text, re.MULTILINE):
        src, dst = m.group(1), m.group(2)
        if src not in labels or dst not in labels:
            raise ValueError("edge to an unnamed node")
        succ.setdefault(read_tla_state(labels[src]), set()).add(read_tla_state(labels[dst]))
    return succ


# The JVM flags of every TLC run. A run is tiny, so the cost is start-up and JIT: C1 only, and an AppCDS archive of
# TLC's classes (build_cds). The flags change no verdict. SKILL.md, "JVM flags", has the measurement.
TLC_JVM = ["-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1"]


def scratch_jvm(folder):
    """Moves the preferences and temporary files of a child JVM into its own scratch folder."""
    return ["-Djava.util.prefs.userRoot=" + folder, "-Djava.io.tmpdir=" + folder]


WARM = """---- MODULE Warm ----
EXTENDS Integers, Sequences, FiniteSets, TLC
CONSTANTS Undef, C_1
VARIABLES C_n, D, k
Init == C_n = [o \\in {C_1} |-> 0] /\\ D = {} /\\ k = 0
Next == /\\ k = 0 /\\ k' = 1 /\\ D' = D /\\ C_n' = [C_n EXCEPT ![C_1] = IF C_n[C_1] < 2 THEN C_n[C_1] + 1 ELSE Undef]
Spec == Init /\\ [][Next]_<<C_n, D, k>>
====
"""


def build_cds(tlc_jar, wroot):
    """Archives TLC's classes once per run, by one TLC run on a small spec, and adds the archive to TLC_JVM.

    The archive only speeds up class loading. When it cannot be built, TLC runs without it."""
    wdir = os.path.join(wroot, "cds")
    os.makedirs(wdir, exist_ok=True)
    jsa = os.path.join(wdir, "tlc.jsa")
    with open(os.path.join(wdir, "Warm.tla"), "w", encoding="utf-8") as fh:
        fh.write(WARM)
    with open(os.path.join(wdir, "Warm.cfg"), "w", encoding="utf-8") as fh:
        fh.write("CONSTANTS\n  Undef = Undef\n  C_1 = C_1\nSPECIFICATION Spec\nCHECK_DEADLOCK FALSE\n")
    proc = subprocess.run(["java"] + TLC_JVM + scratch_jvm(wdir) + ["-XX:ArchiveClassesAtExit=" + jsa, "-cp", tlc_jar, "tlc2.TLC", "-nowarning",
                          "-workers", "1", "-metadir", os.path.join(wdir, "meta"), "-config", "Warm.cfg", "-dump",
                          "dot,actionlabels", os.path.join(wdir, "Warm.dot"), "Warm"], cwd=wdir, capture_output=True,
                          text=True, check=False)
    if proc.returncode == 0 and os.path.exists(jsa):
        TLC_JVM.append("-XX:SharedArchiveFile=" + jsa)
    else:
        print("steps: no class archive for TLC, it runs without one: " + proc.stdout[-300:])


def run_tlc(tlc_jar, wdir, chunkname, action, sts, tag):
    """Runs TLC on the generated module with the given states as initial states.

    Returns ('ok', {source: {targets}}) or ('assert', message) or ('fail', output)."""
    jdir = os.path.join(wdir, tag)
    os.makedirs(jdir, exist_ok=True)
    for f in (f"{chunkname}.tla",):
        shutil.copy(os.path.join(wdir, "out", f), jdir)
    with open(os.path.join(jdir, "J.tla"), "w", encoding="utf-8") as fh:
        fh.write(judge_module(chunkname, action, sts))
    with open(os.path.join(wdir, "out", f"{chunkname}.cfg"), encoding="utf-8") as fh:
        cfg = [x for x in fh.read().splitlines() if not x.startswith("INVARIANT")]
    cfg = [x.replace("SPECIFICATION Spec", "SPECIFICATION SpecJ") for x in cfg]
    with open(os.path.join(jdir, "J.cfg"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(cfg) + "\n")
    dot = os.path.join(jdir, "J.dot")
    proc = subprocess.run(["java"] + TLC_JVM + scratch_jvm(jdir) + ["-cp", tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1",
                           "-metadir", os.path.join(jdir, "meta"), "-config", "J.cfg", "-dump", "dot,actionlabels",
                           dot, "J"], cwd=jdir, capture_output=True, text=True, check=False)
    out = proc.stdout
    if proc.returncode == 14:
        m = re.search(r"the second argument was:\n\"(.*)\"", out)
        return ("assert", m.group(1) if m else out)
    if proc.returncode != 0:
        return ("fail", out[-600:])
    with open(dot, encoding="utf-8") as fh:
        succ = read_dot(fh.read())
    shutil.rmtree(jdir)
    return ("ok", succ)


def compare_one(use, tlc_result, state):
    """Returns None when USE and TLC agree on one case, else a finding text."""
    kind = tlc_result[0]
    if kind == "fail":
        return "TLC did not run: " + tlc_result[1]
    if use[0] == "refused":
        if kind == "ok" and not tlc_result[1].get(state):
            return None
        return f"USE refuses the call, TLC {describe_tlc(tlc_result, state)}"
    if use[0] in ("assert", "error"):
        if kind == "assert":
            if "pool of D" in tlc_result[1] and state[2] >= 1:
                return None  # the documented bound is reached before USE's own failure
            if use[0] == "assert" and re.sub(r"\s+", "", use[1]) not in re.sub(r"\s+", "", tlc_result[1]):
                return f"assert text differs: USE '{use[1]}', TLC '{tlc_result[1]}'"
            return None
        if kind == "ok" and not tlc_result[1].get(state):
            return None
        return f"USE fails ({use[0]}: {use[1]}), TLC {describe_tlc(tlc_result, state)}"
    after = use[1]
    if after[3] == "multi" or after[2] > 1:
        if kind == "assert" and "pool of D" in tlc_result[1]:
            return None
        return f"USE creates a second D, TLC {describe_tlc(tlc_result, state)}"
    if kind == "ok" and tlc_result[1].get(state) == {after}:
        return None
    return f"USE ends in {after}, TLC {describe_tlc(tlc_result, state)}"


def describe_tlc(result, state):
    if result[0] == "assert":
        return f"stops with Assert '{result[1]}'"
    return f"gives {sorted(map(str, result[1].get(state, set())))}"


def needs_single_run(use):
    if use[0] in ("assert", "error"):
        return True
    return use[0] == "ok" and (use[1][3] == "multi" or use[1][2] > 1)


def judge_identity(tlc_jar):
    """The inputs that every verdict shares: this script, the Python that runs it, the TLC jars and the JVM.

    TLC also loads CommunityModules.jar and CommunityModules-deps.jar from the folder of tla2tools.jar when they exist."""
    h = hashlib.sha256()
    tlc_dir = os.path.dirname(tlc_jar)
    for path in (os.path.abspath(__file__), tlc_jar, os.path.join(tlc_dir, "CommunityModules.jar"),
                 os.path.join(tlc_dir, "CommunityModules-deps.jar")):
        if os.path.exists(path):
            with open(path, "rb") as fh:
                h.update(repr((os.path.basename(path), hashlib.sha256(fh.read()).hexdigest())).encode())
    h.update(sys.version.encode())
    java = subprocess.run(["java", "-version"], capture_output=True, text=True, check=True).stderr
    h.update("".join(x for x in java.splitlines(True) if not x.startswith("Picked up")).encode())
    return h.hexdigest()


def chunk_digest(identity, wdir, name, chunk, use):
    """The digest of every input of the chunk's verdicts: the same digest gives the same verdicts.

    It covers every file the plugin wrote, of which TLC reads K<k>.tla and K<k>.cfg, and the parsed USE results."""
    h = hashlib.sha256(identity.encode())
    h.update(repr((name, chunk, sorted(use.items()))).encode())
    out = os.path.join(wdir, "out")
    for f in sorted(os.listdir(out)):
        with open(os.path.join(out, f), "rb") as fh:
            h.update(repr((f, hashlib.sha256(fh.read()).hexdigest())).encode())
    return h.hexdigest()


def use_stage(args, name, chunk, wdir):
    """Runs the chunk's model through USE. Returns (USE results, None), or (None, finding) when no module was written."""
    with open(os.path.join(wdir, f"{name}.use"), "w", encoding="utf-8") as fh:
        fh.write(model_text(name, chunk))
    pres = {i: pre for i, (_, pre) in chunk}
    pres_flag = {i: bool(p) for i, p in pres.items()}
    with open(os.path.join(wdir, "cmds"), "w", encoding="utf-8") as fh:
        fh.write(use_cmds(chunk, pres_flag))
    home = os.path.join(wdir, "home")
    subprocess.run([args.use_home_script, args.use_home, args.plugin_jar, home], check=True)
    with open(os.path.join(wdir, "cmds"), encoding="utf-8") as fin:
        proc = subprocess.run(["java"] + scratch_jvm(wdir) + ["-jar", os.path.join(args.use_home, "lib", "use-gui.jar"), f"-H={home}", "-nogui",
                               "-nr", f"{name}.use"], cwd=wdir, stdin=fin, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                              check=False)
    transcript = proc.stdout
    if not os.path.exists(os.path.join(wdir, "out", f"{name}.tla")):
        return None, (name, "no module was generated: " + transcript[-400:])
    return parse_use(transcript, chunk, pres_flag), None


def tlc_stage(args, name, chunk, use, wdir):
    """Judges every case of the chunk with TLC on the module in wdir/out. Returns (stats, findings)."""
    stats, findings = Counter(), []
    for i, (body, pre) in chunk:
        sts = states(uses_d(body))
        label = f"op{i} [{body or 'empty'}{' pre ' + pre if pre else ''}]"
        batch = [si for si in range(len(sts)) if (i, si) in use and not needs_single_run(use[(i, si)])]
        singles = [si for si in range(len(sts)) if (i, si) in use and needs_single_run(use[(i, si)])]
        missing = len(sts) - len(batch) - len(singles)
        if missing:
            findings.append((label, f"USE transcript lacks {missing} states"))
        results = {}
        if batch:
            res = run_tlc(args.tlc_jar, wdir, name, f"C_op{i}", [sts[si] for si in batch], f"t{i}")
            if res[0] == "ok":
                results.update({si: res for si in batch})
            else:
                singles += batch
        for si in singles:
            results[si] = run_tlc(args.tlc_jar, wdir, name, f"C_op{i}", [sts[si]], f"t{i}_{si}")
        for si, res in results.items():
            stats["cases"] += 1
            stats["use-" + use[(i, si)][0]] += 1
            problem = compare_one(use[(i, si)], res, sts[si])
            if problem:
                findings.append((label, f"state {sts[si]}: {problem}"))
    return stats, findings


def check_chunk(args, idx, chunk, wroot):
    """Returns (stats, findings, digest, skipped): skipped is True when the chunk's digest passed before."""
    name = f"K{idx}"
    wdir = os.path.join(wroot, name)
    shutil.rmtree(wdir, ignore_errors=True)
    os.makedirs(wdir)
    use, failure = use_stage(args, name, chunk, wdir)
    if failure:
        return Counter(), [failure], None, False
    digest = chunk_digest(args.identity, wdir, name, chunk, use)
    if chunk[0][0] >= args.always and digest in args.passed:
        if not args.keep:
            shutil.rmtree(wdir)
        return Counter(skipped=sum(len(states(uses_d(body))) for _, (body, _) in chunk)), [], digest, True
    stats, findings = tlc_stage(args, name, chunk, use, wdir)
    if not args.keep:
        shutil.rmtree(wdir)
    return stats, findings, digest, False


def chunk_of(idx):
    return list(enumerate(bodies()))[idx * CHUNK:(idx + 1) * CHUNK]


def stage_main(argv):
    """The Bazel stages (prototype P13): one process per chunk and stage; Bazel's action cache selects the chunks.

    use <k> <USE home> <plugin jar> <out file>: writes the files the plugin wrote to out/ and the USE results.
    tlc <k> <tla2tools.jar> <USE stage file> <out file>: writes the chunk's stats and findings.
    gather <verdict file>...: prints the summary of a whole run and returns its exit code."""
    stage, rest = argv[0], argv[1:]
    if stage == "gather":
        total, findings = Counter(), []
        for path in rest:
            with open(path, encoding="utf-8") as fh:
                stats, found = ast.literal_eval(fh.read())
            total.update(stats)
            findings += found
        return report(len(rest) * CHUNK, total, findings)
    idx, out_file = int(rest[0]), rest[-1]
    name, chunk = f"K{idx}", chunk_of(idx)
    wdir = tempfile.mkdtemp(prefix="steps-")
    args = argparse.Namespace(keep=None)
    if stage == "use":
        here = os.path.dirname(os.path.abspath(__file__))
        args.use_home_script = os.path.join(here, "..", "verify-tla-plugin", "scripts", "use-home.sh")
        args.use_home, args.plugin_jar = (os.path.abspath(x) for x in rest[1:3])
        use, failure = use_stage(args, name, chunk, wdir)
        files = {}
        if use is not None:
            for f in sorted(os.listdir(os.path.join(wdir, "out"))):
                with open(os.path.join(wdir, "out", f), encoding="utf-8") as fh:
                    files[f] = fh.read()
        data = repr((files, sorted(use.items()) if use else None, failure))
    else:
        args.tlc_jar = os.path.abspath(rest[1])
        with open(rest[2], encoding="utf-8") as fh:
            files, use, failure = ast.literal_eval(fh.read())
        if failure:
            data = repr(({}, [failure]))
        else:
            os.makedirs(os.path.join(wdir, "out"))
            for f, text in files.items():
                with open(os.path.join(wdir, "out", f), "w", encoding="utf-8") as fh:
                    fh.write(text)
            build_cds(args.tlc_jar, wdir)
            stats, findings = tlc_stage(args, name, chunk, dict(use), wdir)
            data = repr((dict(stats), findings))
    shutil.rmtree(wdir, ignore_errors=True)
    with open(out_file, "w", encoding="utf-8") as fh:
        fh.write(data + "\n")
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--keep")
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--jobs", type=int, default=4)
    ap.add_argument("--store")
    ap.add_argument("--always", type=int, default=40)
    args = ap.parse_args()
    here = os.path.dirname(os.path.abspath(__file__))
    args.use_home_script = os.path.join(here, "..", "verify-tla-plugin", "scripts", "use-home.sh")
    args.use_home, args.plugin_jar, args.tlc_jar = (os.path.abspath(x) for x in (args.use_home, args.plugin_jar,
                                                                              args.tlc_jar))
    args.identity = judge_identity(args.tlc_jar)
    args.passed = set()
    if not args.store:
        print("steps: no store, every chunk is judged")
    elif os.path.exists(args.store):
        with open(args.store, encoding="utf-8") as fh:
            args.passed = {x.strip() for x in fh if x.strip()}
        print(f"steps: the store {args.store} holds {len(args.passed)} digests of chunks that passed")
    else:
        print(f"steps: the store {args.store} does not exist, every chunk is judged")
    scope = list(enumerate(bodies()))
    if args.limit:
        scope = scope[:args.limit]
    chunks = [scope[i:i + CHUNK] for i in range(0, len(scope), CHUNK)]
    wroot = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="steps-")
    os.makedirs(wroot, exist_ok=True)
    build_cds(args.tlc_jar, wroot)
    total, findings, passed, judged = Counter(), [], set(), 0
    with ThreadPoolExecutor(max_workers=args.jobs) as pool:
        results = pool.map(lambda ic: check_chunk(args, ic[0], ic[1], wroot), enumerate(chunks))
        for chunk, (stats, found, digest, skipped) in zip(chunks, results):
            total.update(stats)
            findings += found
            if digest and not found:
                passed.add(digest)
            first, last = chunk[0][0], chunk[-1][0]
            if skipped:
                why = "skipped, its digest passed in an earlier run"
            elif first < args.always:
                why = f"judged, always (first {args.always} bodies)"
            else:
                why = "judged, its digest is not in the store"
            judged += not skipped
            print(f"steps: chunk {first // CHUNK} (bodies {first}-{last}) {(digest or 'none')[:12]} {why}")
    if not args.keep:
        shutil.rmtree(wroot, ignore_errors=True)
    if args.store:
        os.makedirs(os.path.dirname(os.path.abspath(args.store)), exist_ok=True)
        with open(args.store + ".tmp", "w", encoding="utf-8") as fh:
            fh.write("".join(f"{x}\n" for x in sorted(args.passed | passed)))
        os.replace(args.store + ".tmp", args.store)
    print(f"steps: judged {judged} of {len(chunks)} chunks, skipped {total['skipped']} cases whose generated spec, "
          "USE results, judge, TLC jar and JVM equal those of a chunk that passed")
    return report(len(scope), total, findings)


def report(scope_size, total, findings):
    print(f"scope: {scope_size} bodies, {total['cases']} cases judged "
          f"(USE ok {total['use-ok']}, refused {total['use-refused']}, assert {total['use-assert']}, "
          f"other error {total['use-error']})")
    if total["cases"] == 0:
        print("FAIL 0 cases")
        return 1
    if findings:
        print(f"FAIL {len(findings)} findings in {len({f[0] for f in findings})} bodies")
        kinds = Counter(re.sub(r"state \(.*?\): ", "", t)[:70] for _, t in findings)
        for text, n in kinds.most_common(12):
            print(f"  {n} x {text}")
        for label, text in findings[:15]:
            print(f"  {label}: {text}")
        return 1
    print(f"PASS {total['cases']} cases")
    return 0


if __name__ == "__main__":
    sys.exit(stage_main(sys.argv[1:]) if sys.argv[1:2] and sys.argv[1] in ("use", "tlc", "gather") else main())
