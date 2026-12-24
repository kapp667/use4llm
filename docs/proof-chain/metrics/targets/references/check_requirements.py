"""Transcribe each requirements.md into a small explorer and compare its counts with TLC's expected.tsv."""
from collections import Counter
from itertools import product, combinations, permutations
from pathlib import Path
T=Path(__file__).resolve().parent
def subs(s):
    s=sorted(s); return [frozenset(c) for n in range(1,len(s)+1) for c in combinations(s,n)]
def put(t,i,v): return t[:i]+(v,)+t[i+1:]
R3=range(3)
def disruptor(f):
    # publication cursor, read cursors, second step next (thread 0 is the producer), slot values, writers, readers, read lists
    E=frozenset()
    def step(s):
        p,rc,busy,val,wr,rd,seen=s; n=p+1
        if not busy[0] and all(c>=n-4 for c in rc): yield "BeginWrite",(p,rc,put(busy,0,True),put(val,n%4,n),put(wr,n%4,wr[n%4]|{0}),rd,seen)
        if busy[0] and n<=9: yield "Publish",(n,rc,put(busy,0,False),val,put(wr,n%4,wr[n%4]-{0}),rd,seen)
        for c in R3:
            t=c+1; m=rc[c]+1
            if not busy[t] and p>=m: yield "BeginRead",(p,put(rc,c,m) if f else rc,put(busy,t,True),val,wr,put(rd,m%4,rd[m%4]|{t}),put(seen,c,seen[c]+(val[m%4],)))
            if busy[t]:
                k=(rc[c] if f else m)%4
                yield "EndRead",(p,rc if f else put(rc,c,m),put(busy,t,False),val,wr,put(rd,k,rd[k]-{t}),seen)
    return [(-1,(-1,)*3,(False,)*4,(None,)*4,(E,)*4,(E,)*4,((),)*3)],step
def allocator(f):
    E=frozenset(); res=subs({0,1})
    def step(s):
        w,h,l=s; free={0,1}-set().union(*h)
        for c in R3:
            for x in res:
                if not w[c] and not h[c]: yield "Request",(put(w,c,x),h,l)
                if x<=free and x<=w[c] and c in l and (f or not any(w[d]&x for d in l[:l.index(c)])):
                    r=w[c]-x; yield "Allocate",(put(w,c,r),put(h,c,h[c]|x),l if r else tuple(d for d in l if d!=c))
                if x<=h[c]: yield "Return",(w,put(h,c,h[c]-x),l)
        new=[c for c in R3 if w[c] and c not in l]
        if new:
            for p in permutations(new): yield "Schedule",(w,h,l+p)
    return [((E,)*3,(E,)*3,())],step
def twophase(f):
    def step(s):
        r,an,t,rec=s
        for n in R3:
            if r[n]=="working": yield "RMPrepare",(put(r,n,"prepared"),an|{n},t,rec); yield "RMChooseToAbort",(put(r,n,"aborted"),an,t,rec)
            if t=="committed": yield "RMRcvCommitMsg",(put(r,n,"committed"),an,t,rec)
            if t=="aborted": yield "RMRcvAbortMsg",(put(r,n,"aborted"),an,t,rec)
            if t=="init" and n in an: yield "TMRcvPrepared",(r,an,t,rec|{n})
        if t=="init":
            if len(rec)==3: yield "TMCommit",(r,an,"committed",rec)
            if not f: yield "TMAbort",(r,an,"aborted",rec)
    return [(("working",)*3,frozenset(),"init",frozenset())],step
def elevator(f):
    # person (place, dest, waiting), place ("f",n) or ("e",n); elevator (floor, dir, open, buttons)
    E=frozenset(); F=(1,2); dirn=lambda a,b:"up" if b>a else "down"
    init=[(tuple((("f",l),d,False) for l,d in ps),E,tuple((x,"stat",False,E) for x in es))
          for ps in product(product(F,F),repeat=2) for es in product(F,F)]
    def step(s):
        P,C,L=s; two=(0,1)
        place=lambda e,c:L[e][:2]==c
        group=lambda x,d:[p for p in two if P[p][0]==("f",x) and P[p][2] and dirn(x,P[p][1])==d]
        for p in two:
            (k,l),d,w=P[p]
            if k=="f" and not w:
                for x in F:
                    if x!=l: yield "PickNewDestination",(put(P,p,((k,l),x,w)),C,L)
                if l!=d:
                    c=(l,dirn(l,d)); served=any(L[e][2] and place(e,c) for e in two)
                    yield "CallElevator",(put(P,p,((k,l),d,True)),C if served else C|{c},L)
        for e in two:
            fl,d,op,b=L[e]; nxt=fl+1 if d=="up" else fl-1
            canopen=not op and (any(place(e,c) for c in C) or fl in b)
            if canopen: yield "OpenElevatorDoors",(P,C-{(fl,d)},put(L,e,(fl,d,True,b-{fl})))
            g=group(fl,d) if op and d!="stat" else []
            if g:
                Q=tuple((("e",e),)+P[p][1:] if p in g else P[p] for p in two)
                yield "EnterElevator",(Q,C,put(L,e,(fl,d,op,b|{P[p][1] for p in g})))
            out=[p for p in two if op and P[p][0]==("e",e) and P[p][1]==fl]
            if out: yield "ExitElevator",(tuple((("f",fl),P[p][1],False) if p in out else P[p] for p in two),C,L)
            if op and not g and (f or not out): yield "CloseElevatorDoors",(P,C,put(L,e,(fl,d,False,b)))
            if d!="stat" and not op and fl not in b and nxt in F and all(place(1-e,c) for c in C if place(e,c)):
                yield "MoveElevator",(P,C,put(L,e,(nxt,d,op,b)))
            if not op and not canopen and nxt not in F: yield "StopElevator",(P,C,put(L,e,(fl,"stat",op,b)))
        for c in C:
            cand=[e for e in two if L[e][1]=="stat" or L[e][1]==c[1] and (L[e][0]==c[0] or dirn(L[e][0],c[0])==c[1])]
            if cand:
                e=min(cand,key=lambda e:(abs(L[e][0]-c[0]),e))
                yield "DispatchElevator",(P,C,put(L,e,c+L[e][2:]) if L[e][1]=="stat" else L)
    return init,step
def order(f):
    price=(1,2)
    def step(s):
        O,st,ba=s; tot=lambda l:sum(q*p for q,p in zip(l,price))
        if len(O)<2:
            for c in (0,1): yield "OpenOrder",(O+((c,"draft",(0,0)),),st,ba)
        for o,(c,x,l) in enumerate(O):
            S=lambda x2,l2=l,st2=st,ba2=ba:(put(O,o,(c,x2,l2)),st2,ba2)
            if x=="draft":
                for p in (0,1):
                    if l[p]: yield "RemoveLine",S(x,put(l,p,0))
                    else:
                        for q in (1,2): yield "AddLine",S(x,put(l,p,q))
                if any(l) and all(a>=q for a,q in zip(st,l)): yield "Place",S("placed",l,tuple(a-q for a,q in zip(st,l)))
            if x=="placed" and ba[c]>=tot(l): yield "Pay",S("paid",l,st,put(ba,c,ba[c]-tot(l)))
            if x=="paid": yield "Ship",S("shipped")
            if x in("draft","placed","paid"):
                back=x=="placed" or x=="paid" and not f
                yield "Cancel",S("cancelled",l,tuple(a+q for a,q in zip(st,l)) if back else st,put(ba,c,ba[c]+tot(l)) if x=="paid" else ba)
        if len(O)==2 and all(x[1] in("shipped","cancelled") for x in O): yield "Finished",s
    return [((),(2,1),(3,2))],step
def approval(f):
    mgr=(1,2,None); lim=(0,1,2)
    def step(s):
        Q,dep,sp=s
        if len(Q)<2:
            for e in (0,1):
                for a in (1,2):
                    for k in "ht": yield "Submit",(Q+((e,a,k,"pending",mgr[e],()),),dep,sp)
        for r,(q,a,k,x,g,D) in enumerate(Q):
            if x!="pending": continue
            auth=lim[g]>=a and (k=="h" or g==2)
            for e in R3:
                for yes in (True,False):
                    if (e==g or g==1 and e==dep) and (f or e!=q) and not(yes and auth and sp+a>3):
                        D2=D+((e,g,yes),)
                        new=(q,a,k,"rejected",g,D2) if not yes else (q,a,k,"approved",g,D2) if auth else (q,a,k,x,mgr[g],D2)
                        yield "Decide",(put(Q,r,new),dep,sp+a if yes and auth else sp)
            yield "Withdraw",(put(Q,r,(q,a,k,"withdrawn",g,D)),dep,sp)
        if dep is None:
            for d in (0,2): yield "Delegate",(Q,d,sp)
        else: yield "Revoke",(Q,None,sp)
    return [((),None,0)],step
failed=False
for fn in (disruptor,allocator,twophase,elevator,order,approval):
    rows=[l.split("\t") for l in (T/fn.__name__/"expected.tsv").read_text().splitlines()]
    for faulty in (False,True):
        init,step=fn(faulty); seen=set(init); todo=list(seen); acts=Counter(); stuck=0
        while todo:
            s=todo.pop(); n=0
            for a,t in step(s):
                n+=1; acts[a]+=1
                if t not in seen: seen.add(t); todo.append(t)
            stuck+=n==0
        v="faulty" if faulty else "reference"
        want={r[2]:r[3] for r in rows if r[0]==v and r[1] in("states","action") and r[3]!="0"}
        got={k:str(c) for k,c in acts.items()}|{"distinct":str(len(seen)),"initial":str(len(init)),"generated":str(len(init)+sum(acts.values()))}
        dl=next(r[3] for r in rows if r[0]==v and r[2]=="NoDeadlock")
        ok=want==got and (dl=="violated")==(stuck>0)
        failed|=not ok
        print("OK  " if ok else "DIFF",fn.__name__,v,len(seen),"blocked",stuck,"" if ok else {k:(want.get(k),got.get(k)) for k in want|got if want.get(k)!=got.get(k)})
raise SystemExit(failed)
