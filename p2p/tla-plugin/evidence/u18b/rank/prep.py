"""prep.py MODEL.use INIT.cmd OUT.use EXTRA_JSON: add the settings a user must add. Pools from the script, or 'pools'."""
import json, re, sys
src, cmds, out, extra = open(sys.argv[1]).read(), sys.argv[2], sys.argv[3], json.loads(sys.argv[4] if len(sys.argv) > 4 else "{}")
import os
def lines(p):
    for l in open(p):
        l = l.strip()
        if l.startswith("open "):
            yield from lines(os.path.join(os.path.dirname(p), l[5:].strip()))
        elif l:
            yield l
decl, body, pools, consts = [], [], {}, []
for l in lines(cmds):
    if l.startswith("constants "): consts.append(l); continue
    if not l.startswith("!"): continue
    l = l[1:]
    if m := re.match(r"new (\w+)\('(\w+)'\)$", l):
        c, n = m.groups(); pools[c] = pools.get(c, 0) + 1
        decl.append(f"v_{n} : {c}"); body.append(f"v_{n} := new {c}")
    elif m := re.match(r"insert \((\w+), *(\w+)\) into (\w+)$", l):
        body.append(f"insert (v_{m[1]}, v_{m[2]}) into {m[3]}")
    elif m := re.match(r"(\w+)\.(\w+) := (.*)$", l):
        body.append(f"v_{m[1]}.{m[2]} := {m[3]}")
    else: sys.exit("line not understood: " + l)
pools.update(extra.get("pools", {}))
def cls(m):
    n = m[2]
    return m[0] if n not in pools else f'@tla(objects="{pools[n]}")\n{m[0]}'
s = re.sub(r"^((?:abstract )?class|associationclass) (\w+)", cls, src, flags=re.M)
ms = ' '.join([]) or ', '.join(f'{k}="{v}"' for k, v in {"init": "World::setup", "invariants": "every-state", **extra.get("model", {})}.items())
s = re.sub(r"^model ", f"@tla({ms})\nmodel ", s, count=1, flags=re.M)
w = '@tla(objects="1")\nclass World\noperations\n  setup()\n  begin\n    declare ' + ", ".join(decl) + ";\n    " + ";\n    ".join(body) + "\n  end\n" + extra.get("queries", "") + "end\n\n"
i = re.search(r"^(@tla\(objects=.*\)\n)?((abstract )?class|associationclass) ", s, flags=re.M).start()
s = s[:i] + w + s[i:]
for a, b in extra.get("sub", []): 
    if not re.search(a, s, flags=re.M | re.S): sys.exit("no match " + a)
    s = re.sub(a, b, s, flags=re.M | re.S)
open(out, "w").write(s)
open(os.path.join(os.path.dirname(os.path.abspath(out)), "run.cmd"), "w").write("\n".join(consts + ["info model" if 0 else "", f"tla -check -tlc {os.environ['JAR']} out"]) + "\n")
