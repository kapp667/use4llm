-- Two birth calls interleaved: both check before either writes.
!c1 := new BirthCall
!c2 := new BirthCall
!c1.birthCheck('Ada')
!c2.birthCheck('Ada')
!c1.birthWrite()
check
!c2.birthWrite()
check
? Person.allInstances->collect(name)
exit
