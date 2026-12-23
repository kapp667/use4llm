!new A('a1')
!new B('b1')
!openter a1 run()
!new L('l1') between (a1,b1)
!opexit
!openter a1 run()
!destroy l1
!opexit
