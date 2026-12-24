!create p : Plugin
!p.build()
check
? Component.allInstances()->sortedBy(c | c.name)->iterate(c; acc : String = 'component\tpackage\tports_used\tmay_use\n' | acc.concat(c.name).concat('\t').concat(c.pkg).concat('\t').concat(c.used->collect(p | p.name)->sortedBy(s | s)->iterate(s; a : String = '' | if a = '' then s else a.concat(',').concat(s) endif)).concat('\t').concat(c.mayUse->sortedBy(s | s)->iterate(s; a : String = '' | if a = '' then s else a.concat(',').concat(s) endif)).concat('\n'))
? Port.allInstances()->select(p | p.test)->collect(p | 'test_port\t'.concat(p.name))->union(Component.allInstances()->select(c | c.mayUse->notEmpty())->collect(c | 'use_allowed\t'.concat(c.pkg).concat('..')))->union(Component.allInstances()->select(c | c.holdsConstants)->collect(c | 'constants_in\t'.concat(c.pkg).concat('..')))->sortedBy(s | s)->iterate(s; acc : String = 'rule\tvalue\n' | acc.concat(s).concat('\n'))
? Method.allInstances()->collect(m | m.port.name.concat('\t').concat(m.name).concat('\t').concat(if m.isStatic then 'static' else 'instance' endif).concat('\t').concat(m.returns).concat('\t').concat(m.params))->sortedBy(s | s)->iterate(s; acc : String = 'port\tmethod\tkind\treturns\tparams\n' | acc.concat(s).concat('\n'))
? Refusal.allInstances()->collect(r | r.name.concat('\t').concat(r.template))->sortedBy(s | s)->iterate(s; acc : String = 'name\ttemplate\n' | acc.concat(s).concat('\n'))
? Component.allInstances()->sortedBy(c | c.name)->iterate(c; acc : String = 'component\teffect\towner\n' | c.effects->sortedBy(x | x)->iterate(x; a : String = acc | a.concat(c.name).concat('\t').concat(x).concat('\t').concat(c.effectOwner).concat('\n')))
? Entry.allInstances()->sortedBy(x | x.name)->iterate(x; acc : String = 'class\tinterface\tshellcmd\tlabel\thelp\n' | acc.concat(x.name).concat('\t').concat(x.iface).concat('\t').concat(x.shellCmd).concat('\t').concat(x.label).concat('\t').concat(x.help).concat('\n'))
? VerdictOutcome.allInstances()->sortedBy(o | o.name)->sortedBy(o | o.status)->iterate(o; acc : String = 'name\tstatus\n' | acc.concat(o.name).concat('\t').concat(o.status.toString()).concat('\n'))
exit
