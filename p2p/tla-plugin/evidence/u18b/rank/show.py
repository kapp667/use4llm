import json, sys, collections, re
d = sys.argv[1]
t = open(d + "/t.txt").read()
try: v = json.load(open(d + "/out/tla-verdict.json"))
except Exception as e: print("no verdict", e); print(t[-1500:]); sys.exit()
sl = v.pop("slice", []) or []
v.pop("refusals", None)
print({k: v[k] for k in v if k not in("schema",)})
g = collections.defaultdict(collections.Counter)
for e in sl:
    g[e["kind"]][e["status"] + (":" + e.get("reason", e.get("code", "dep")) if e["status"] != "translated" else "")] += 1
for k in g: print("  ", k, dict(g[k]))
if len(sys.argv) > 2:
    for e in sl:
        if e["status"] != "translated": print("     ", e)
for l in t.splitlines():
    if "Error" in l or "scope" in l or re.search(r"line \d+:\d+|m.use:\d+", l): print("  |", l[:260])
