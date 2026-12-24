info model
!new A('a1')
!new B('b1')
!insert (a1{'k'},b1) into Q
!insert (a1,a1,b1) into R
!a1.run()
? self.x
c
? a1.x
!openter a1 grow()
!new A('a2')
!new L('l1') between (a2,b1)
!opexit
exit
