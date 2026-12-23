-- The processes run it. Carol is the deputy of Bob. She decides for Bob on a travel request, which passes it on
-- to her, and then for herself. The authority of Bob counts first, although Carol answers. Bob withdraws his request.
open ../start.cmd
step ann 1 1 2
step bob 3 3
step Request1 1 2
step Request1 3 2
? Tuple{s = Request1.status, to = Request1.assignee}
check
step bob 4
step Request1 2 2
step Request1 3 2
? Request1.decisions->collect(d | Tuple{by = d.decider, on = d.onBehalfOf, a = d.answer})
step bob 1 2 1
step bob 2 1
? Tuple{s = Request2.status, spent = budget.spent, deputy = bob.deputy}
check
exit
