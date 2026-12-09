!create p : Plugin
!p.build()
check
? Component.allInstances()->sortedBy(c | c.name)->iterate(c; acc : String = 'component\tpackage\tports_used\tmay_use\n' | acc.concat(c.name).concat('\t').concat(c.pkg).concat('\t').concat(c.used->collect(p | p.name)->sortedBy(s | s)->iterate(s; a : String = '' | if a = '' then s else a.concat(',').concat(s) endif)).concat('\t').concat(c.mayUse->sortedBy(s | s)->iterate(s; a : String = '' | if a = '' then s else a.concat(',').concat(s) endif)).concat('\n'))
? Port.allInstances()->select(p | p.test)->collect(p | 'test_port\t'.concat(p.name))->union(Component.allInstances()->select(c | c.mayUse->notEmpty())->collect(c | 'use_allowed\t'.concat(c.pkg).concat('..')))->union(Component.allInstances()->select(c | c.holdsConstants)->collect(c | 'constants_in\t'.concat(c.pkg).concat('..')))->sortedBy(s | s)->iterate(s; acc : String = 'rule\tvalue\n' | acc.concat(s).concat('\n'))
? Method.allInstances()->collect(m | m.port.name.concat('\t').concat(m.name).concat('\t').concat(if m.isStatic then 'static' else 'instance' endif).concat('\t').concat(m.returns).concat('\t').concat(m.params))->sortedBy(s | s)->iterate(s; acc : String = 'port\tmethod\tkind\treturns\tparams\n' | acc.concat(s).concat('\n'))
? Refusal.allInstances()->collect(r | r.name.concat('\t').concat(r.template))->sortedBy(s | s)->iterate(s; acc : String = 'name\ttemplate\n' | acc.concat(s).concat('\n'))
exit
