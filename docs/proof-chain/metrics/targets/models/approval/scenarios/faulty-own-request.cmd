-- Bob names Ann as deputy, and Ann approves her own request.
open ../start.cmd
!bob.delegate(ann)
!ann.submit(1, Category::hardware)
check
!ann.decide(Request1, Answer::yes)
? Request1.status
check
exit
