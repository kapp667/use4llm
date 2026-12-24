constants Size = 4, MaxPublished = 10
!new Producer('p')
!new Consumer('c1')
!insert (p, c1) into Subscription
!new Consumer('c2')
!insert (p, c2) into Subscription
!new Consumer('c3')
!insert (p, c3) into Subscription
!new Slot('s0')
!s0.number := 0
!new Slot('s1')
!s1.number := 1
!new Slot('s2')
!s2.number := 2
!new Slot('s3')
!s3.number := 3
