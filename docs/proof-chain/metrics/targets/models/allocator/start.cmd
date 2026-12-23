!new Allocator('allocator')
!new Client('c1')
!new Client('c2')
!new Client('c3')
!new Resource('r1')
!new Resource('r2')
!new Granting('granting1')
!insert (granting1, c1) into GrantingOfClient
!insert (granting1, allocator) into GrantingByAllocator
!new Returning('returning1')
!insert (returning1, c1) into ReturningOfClient
!new Granting('granting2')
!insert (granting2, c2) into GrantingOfClient
!insert (granting2, allocator) into GrantingByAllocator
!new Returning('returning2')
!insert (returning2, c2) into ReturningOfClient
!new Granting('granting3')
!insert (granting3, c3) into GrantingOfClient
!insert (granting3, allocator) into GrantingByAllocator
!new Returning('returning3')
!insert (returning3, c3) into ReturningOfClient
