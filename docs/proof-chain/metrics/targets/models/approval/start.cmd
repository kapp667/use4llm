constants MaxRequests = 2
!new Budget('budget')
!budget.total := 3
!new Employee('ann')
!ann.role := Role::clerk
!ann.limit := 0
!new Employee('bob')
!bob.role := Role::manager
!bob.limit := 1
!new Employee('carol')
!carol.role := Role::director
!carol.limit := 2
!insert (ann, bob) into Management
!insert (bob, carol) into Management
