"""n-1 judge: USE's div and mod against the spec the plugin generates, for a in -20..20 and b in -5..5.

Usage: python3 n1_divmod.py <use_home> <tlc_jar> <divmod.use> <work> [mutant]
USE evaluates Sequence{a, b, a div b, a.mod(b)} for each pair. TLC evaluates the generated operator C_dm on the
same pairs through an ASSUME that prints one row per pair. The script prints the rows that differ and exits 1 when
any row differs or a run fails. With "mutant", UseDiv is replaced by \\div (b = 0 kept Undef); UseMod reads UseDiv.
"""
import os
import re
import subprocess
import sys

use_home, tlc, model, work = sys.argv[1:5]
mutant = len(sys.argv) > 5
os.makedirs(work, exist_ok=True)
pairs = [(a, b) for a in range(-20, 21) for b in range(-5, 6)]
java = ["java", "-jar", use_home + "/lib/use-gui.jar", "-H=" + use_home, "-nogui", "-nr"]


def norm(v):
    return "U" if v in ("null", "Undef") else v


with open(work + "/use.cmd", "w") as f:
    for a, b in pairs:
        f.write(f"? Sequence{{{a}, {b}, {a} div {b}, ({a}).mod({b})}}\n")
out = subprocess.run(java + [model, work + "/use.cmd"], stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=300).stdout
use_rows = set()
for m in re.finditer(r"-> Sequence\{([^}]*)\}", out):
    use_rows.add(tuple(norm(x.strip()) for x in m.group(1).split(",")))

with open(work + "/gen.cmd", "w") as f:
    f.write("tla out\n")
subprocess.run(java + [model, work + "/gen.cmd"], cwd=work, stdin=subprocess.DEVNULL, capture_output=True, timeout=300)
tla = open(work + "/out/DivMod.tla").read()
if mutant:
    tla = re.sub(r"UseDiv\(a, b\) == .*", r"UseDiv(a, b) == IF b = 0 THEN Undef ELSE a \\div b", tla)
probe = "ASSUME \\A a \\in -20..20, b \\in -5..5 : PrintT(<<a, b, C_dm(C_1, a, b)>>)\n"
tla = tla.replace("\n====", "\n" + probe + "====")
os.makedirs(work + "/tlc", exist_ok=True)
open(work + "/tlc/DivMod.tla", "w").write(tla)
cfg = open(work + "/out/DivMod.cfg").read()
open(work + "/tlc/DivMod.cfg", "w").write(cfg)
run = subprocess.run(["java", "-XX:+UseParallelGC", "-cp", tlc, "tlc2.TLC", "-metadir", work + "/tlc/meta", "-config", "DivMod.cfg", "DivMod.tla"],
                     cwd=work + "/tlc", stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=300)
tlc_rows = set()
for m in re.finditer(r"<<(-?\d+), (-?\d+), <<(\S+), (\S+)>>>>", run.stdout):
    tlc_rows.add(tuple(norm(x) for x in m.groups()))
print(f"use rows {len(use_rows)}, tlc rows {len(tlc_rows)}, tlc ok {'No error has been found' in run.stdout}")
diff = sorted(use_rows ^ tlc_rows, key=lambda r: (int(r[0]), int(r[1])))
for r in diff[:10]:
    print(("use " if r in use_rows else "tlc ") + " ".join(r))
ok = len(use_rows) == len(pairs) and not diff and "No error has been found" in run.stdout
print("PASS" if ok else f"FAIL ({len(diff)} rows differ)")
sys.exit(0 if ok else 1)
