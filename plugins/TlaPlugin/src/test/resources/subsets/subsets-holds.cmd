!create Team1 : Team
!Team1.boot()
check
!Team1.join(true)
check

reset
!create Team1 : Team
!Team1.boot()
!Team1.join(false)
check
