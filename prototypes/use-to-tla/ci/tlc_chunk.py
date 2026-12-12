"""One steps chunk in two Bazel actions.

  tlc_chunk.py use <steps_check.py> <java> <USE home> <first> <last> <out dir>
      Runs USE with the plugin on the chunk's bodies; writes <out dir>/K.tla, K.cfg and use.txt.
  tlc_chunk.py tlc <steps_check.py> <java> <tla2tools.jar> <in dir> <first> <last> <verdict>
      Runs TLC on the specs of <in dir> only and writes the verdict: `PASS <n> cases` or `FAIL ...`.
"""
import ast, importlib.util, os, shutil, subprocess, sys, tempfile
from collections import Counter

mode, sc_path, java = sys.argv[1:4]
os.environ["PATH"] = os.path.dirname(os.path.abspath(java)) + os.pathsep + os.environ.get("PATH", "")
spec = importlib.util.spec_from_file_location("steps_check", sc_path)
sc = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sc)
NAME = "K"


def chunk_of(first, last):
    b = sc.bodies()
    return [(i, b[i]) for i in range(int(first), int(last) + 1)]


def use_phase(home, first, last, out):
    home = os.path.abspath(home)
    chunk = chunk_of(first, last)
    wdir = tempfile.mkdtemp()
    with open(os.path.join(wdir, NAME + ".use"), "w") as fh:
        fh.write(sc.model_text(NAME, chunk))
    pres = {i: bool(p) for i, (_, p) in chunk}
    with open(os.path.join(wdir, "cmds"), "w") as fh:
        fh.write(sc.use_cmds(chunk, pres))
    with open(os.path.join(wdir, "cmds")) as fin:
        proc = subprocess.run(["java"] + sc.scratch_jvm(wdir) + ["-jar", os.path.join(home, "lib", "use-gui.jar"),
                              f"-H={home}", "-nogui", "-nr", NAME + ".use"], cwd=wdir, stdin=fin,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, check=False)
    os.makedirs(out, exist_ok=True)
    tla = os.path.join(wdir, "out", NAME + ".tla")
    if not os.path.exists(tla):
        sys.exit("no module was generated: " + proc.stdout[-400:])
    shutil.copy(tla, out)
    shutil.copy(os.path.join(wdir, "out", NAME + ".cfg"), out)
    with open(os.path.join(out, "use.txt"), "w") as fh:
        fh.write(repr(sorted(sc.parse_use(proc.stdout, chunk, pres).items())))


def tlc_phase(tlc_jar, indir, first, last, verdict):
    tlc_jar = os.path.abspath(tlc_jar)
    chunk = chunk_of(first, last)
    wdir = tempfile.mkdtemp()
    os.makedirs(os.path.join(wdir, "out"))
    for f in (NAME + ".tla", NAME + ".cfg"):
        shutil.copy(os.path.join(indir, f), os.path.join(wdir, "out"))
    use = dict(ast.literal_eval(open(os.path.join(indir, "use.txt")).read()))
    stats, findings = Counter(), []
    for i, (body, pre) in chunk:
        sts = sc.states(sc.uses_d(body))
        label = f"op{i} [{body or 'empty'}{' pre ' + pre if pre else ''}]"
        for si in range(len(sts)):
            if (i, si) not in use:
                findings.append(f"{label}: USE transcript lacks state {si}")
                continue
            res = sc.run_tlc(tlc_jar, wdir, NAME, f"C_op{i}", [sts[si]], f"t{i}_{si}")
            stats["cases"] += 1
            problem = sc.compare_one(use[(i, si)], res, sts[si])
            if problem:
                findings.append(f"{label} state {sts[si]}: {problem}")
    with open(verdict, "w") as fh:
        if findings or not stats["cases"]:
            fh.write(f"FAIL {len(findings)} findings, {stats['cases']} cases\n" + "".join(f"  {x}\n" for x in findings))
        else:
            fh.write(f"PASS {stats['cases']} cases\n")


if mode == "use":
    use_phase(*sys.argv[4:8])
elif mode == "tlc":
    tlc_phase(*sys.argv[4:9])
else:
    sys.exit("unknown mode " + mode)
