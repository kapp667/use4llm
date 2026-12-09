!create p : Plugin
!p.build()
check
? Component.allInstances()->size()
? Refusal.allInstances()->size()
? Method.allInstances()->size()
? Entry.allInstances()->size()
exit
