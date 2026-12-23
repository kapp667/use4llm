"""Every import graph of a scope, through `open` in one real USE shell. graphs.py <home> <work> <scope>: any3 | dag5"""
import itertools,os,subprocess,sys,re
home,work,scope=sys.argv[1:4]
def nm(i): return 3 if scope=="names5" and i==4 else i
def scopes():
    if scope=="any3":
        for n in (1,2,3):
            pairs=[(i,j) for i in range(n) for j in range(n)]
            for m in range(1<<len(pairs)):
                for bad in range(1<<n): yield n,[p for k,p in enumerate(pairs) if m>>k&1],bad
    else:
        n=5; pairs=[(i,j) for i in range(n) for j in range(i+1,n)]
        for m in range(1<<len(pairs)):
            for bad in range(1<<n):
                if bin(bad).count("1")<=(1 if scope=="dag5" else 0): yield n,[p for k,p in enumerate(pairs) if m>>k&1],bad
gs=list(scopes()); os.makedirs(work,exist_ok=True)
with open(work+"/start.use","w") as f: f.write("model Start\nclass S\nend\n")
with open(work+"/all.cmd","w") as cmd:
    for g,(n,e,bad) in enumerate(gs):
        d=f"{work}/g{g}"; os.makedirs(d,exist_ok=True)
        for i in range(n):
            imp="".join(f'import C{j} from "f{j}.use"\n' for a,j in e if a==i)
            open(f"{d}/f{i}.use","w").write(imp+f"model M{nm(i)}\nclass C{i}\n"+(f"attributes\n  x : Missing{i}\n" if bad>>i&1 else "")+"end\n")
        cmd.write(f"open {d}/f0.use\n")
    cmd.write("exit\n")
p=subprocess.run(["java","-jar",home+"/lib/use-gui.jar","-H="+home,"-nogui","-nr","start.use","all.cmd"],cwd=work,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
parts=re.split(r"^all\.cmd> open .*$",p.stdout,flags=re.M)[1:]
assert len(parts)==len(gs),(len(parts),len(gs),p.stdout[-500:])
fails=[]; loads=0
for g,((n,e,bad),out) in enumerate(zip(gs,parts)):
    adj={i:[j for a,j in e if a==i] for i in range(n)}
    reach=set(); st=[0]
    while st:
        x=st.pop()
        if x not in reach: reach.add(x); st+=adj[x]
    def onpath(x,seen): return x in seen or any(onpath(y,seen|{x}) for y in adj[x])
    cyc=onpath(0,frozenset())
    clash=any(len({nm(j) for j in adj[i]})<len(adj[i]) for i in reach)
    want=not cyc and not clash and not any(bad>>i&1 for i in reach)
    got="Model M0 (" in out; loads+=got; why=[]
    if got!=want: why.append(f"loads={got} want {want}")
    if ("Cycle detected" in out)!=cyc: why.append(f"cycle message={'Cycle detected' in out} cycle={cyc}")
    for i in range(n):
        c=len(re.findall(rf"/f{i}\.use:\d+:\d+: Expected type name, found `Missing{i}'\.",out)); w=1 if (i in reach and bad>>i&1) else 0
        if c!=w: why.append(f"error of f{i} printed {c} times, want {w}")
    if why: fails.append((g,n,e,bin(bad),why))
print(f"{'FAIL' if fails else 'PASS'} {os.path.basename(home)} {scope}: {len(gs)} graphs, {loads} load, {len(fails)} findings, status {p.returncode}")
for f in fails[:3]: print("  ",f)
