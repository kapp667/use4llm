-- Control: the same two calls run one after the other. The second check sees the name taken.
!c1 := new BirthCall
!c2 := new BirthCall
!c1.birthCheck('Ada')
!c1.birthWrite()
!c2.birthCheck('Ada')
!c2.birthWrite()
check
? Person.allInstances->collect(name)
? c2.free
-- A segment whose guard is false: USE reports a failed precondition, TLC would see a disabled step.
!c1.birthWrite()
exit
