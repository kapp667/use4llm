-- Ann cannot decide on her own request as the deputy of Bob, Carol has nobody to ask, and the budget has a limit.
-- A request over the budget can still be rejected.
open ../start.cmd
check
!carol.submit(1, Category::travel)
c
!bob.delegate(bob)
c
!bob.delegate(ann)
!ann.submit(2, Category::travel)
!ann.decide(Request1, Answer::yes)
c
!bob.decide(Request1, Answer::yes)
!carol.decide(Request1, Answer::yes)
!bob.submit(2, Category::hardware)
!carol.decide(Request2, Answer::yes)
c
!carol.decide(Request2, Answer::no)
!Request2.withdraw()
c
? Tuple{s = Request2.status, spent = budget.spent}
check
exit
