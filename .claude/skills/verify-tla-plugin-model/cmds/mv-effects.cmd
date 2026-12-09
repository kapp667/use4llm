mv -validate effects.properties
info state
? Component.allInstances()->select(c | c.effects->includes('console'))->collect(c | c.name)
check
exit
