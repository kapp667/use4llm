!create p : Plugin
!p.build()
!Run.allInstances()->any(true).start(true, true, false, true)
!Run.allInstances()->any(true).readOk()
!Run.allInstances()->any(true).generateOk()
!Run.allInstances()->any(true).refuse()
check
? Run.allInstances()->collect(r | Sequence{r.stage, r.files.toString(), r.exitCode.toString()})
!Run.allInstances()->any(true).start(true, true, true, true)
!Run.allInstances()->any(true).readOk()
!Run.allInstances()->any(true).generateOk()
!Run.allInstances()->any(true).writeOk()
check
? Run.allInstances()->collect(r | Sequence{r.stage, r.files.toString(), r.exitCode.toString()})
exit
