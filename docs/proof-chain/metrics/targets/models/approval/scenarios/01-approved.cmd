-- Bob has no authority over an amount of 2, so his yes passes the request on to Carol. He decides the amount of 1 himself.
open ../start.cmd
check
!ann.submit(2, Category::hardware)
!bob.decide(Request1, Answer::yes)
? Tuple{s = Request1.status, to = Request1.assignee}
check
!carol.decide(Request1, Answer::yes)
!ann.submit(1, Category::hardware)
!bob.decide(Request2, Answer::yes)
? budget.requests->collect(r | Tuple{s = r.status, to = r.assignee})
? budget.spent
? Request1.decisions->collect(d | Tuple{by = d.decider, on = d.onBehalfOf, a = d.answer})
check
exit
