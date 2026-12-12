import sys, xml.etree.ElementTree as ET, json, re
src = open(sys.argv[1]).read()
# effective-pom of a reactor is wrapped in <projects>
NS='{http://maven.apache.org/POM/4.0.0}'
root = ET.fromstring(src)
projs = root.findall(f'{NS}project') if root.tag.endswith('projects') else [root]
def t(e, p, d=''):
    x = e.find(p.replace('/', '/'+NS).join(['',''])) if False else e.find('/'.join(NS+s for s in p.split('/')))
    return x.text.strip() if x is not None and x.text else d
out=[]
for p in projs:
    m = dict(g=t(p,'groupId'), a=t(p,'artifactId'), v=t(p,'version'), packaging=t(p,'packaging','jar'),
             parent=t(p,'parent/artifactId'))
    m['deps']=[]
    for d in p.findall(f'{NS}dependencies/{NS}dependency'):
        m['deps'].append(dict(g=t(d,'groupId'),a=t(d,'artifactId'),v=t(d,'version'),scope=t(d,'scope','compile'),
            classifier=t(d,'classifier'),type=t(d,'type','jar'),systemPath=t(d,'systemPath'),optional=t(d,'optional')))
    m['repos']=[t(r,'url') for r in p.findall(f'{NS}repositories/{NS}repository')]
    m['pluginRepos']=[t(r,'url') for r in p.findall(f'{NS}pluginRepositories/{NS}pluginRepository')]
    m['execs']=[]
    for pl in p.findall(f'{NS}build/{NS}plugins/{NS}plugin'):
        pg, pa, pv = t(pl,'groupId','org.apache.maven.plugins'), t(pl,'artifactId'), t(pl,'version')
        cfg = pl.find(f'{NS}configuration')
        for ex in pl.findall(f'{NS}executions/{NS}execution'):
            goals=[g.text for g in ex.findall(f'{NS}goals/{NS}goal')]
            ecfg = ex.find(f'{NS}configuration')
            raw = ET.tostring(ecfg, encoding='unicode') if ecfg is not None else ''
            raw = re.sub(r'ns0:|xmlns:ns0="[^"]*"','',raw)
            for g in goals or ['(none)']:
                m['execs'].append(dict(plugin=f'{pg}:{pa}:{pv}', goal=g, phase=t(ex,'phase'), id=t(ex,'id'), cfg=raw[:4000]))
        if cfg is not None:
            m.setdefault('plugincfg',{})[pa]=re.sub(r'ns0:|xmlns:ns0="[^"]*"','',ET.tostring(cfg,encoding='unicode'))[:6000]
    m['profiles']=[t(x,'id') for x in p.findall(f'{NS}profiles/{NS}profile')]
    out.append(m)
json.dump(out, open(sys.argv[2],'w'), indent=1)
for m in out:
    print(m['a'], m['packaging'], 'parent='+m['parent'], 'deps=%d'%len(m['deps']), 'execs=%d'%len(m['execs']), 'repos=',m['repos'], 'profiles=',m['profiles'])
