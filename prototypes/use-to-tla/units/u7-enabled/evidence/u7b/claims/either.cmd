!create b : Box
!b.x := 0
!create fr : FailRun
!fr.b := b
!create rf : RunFail
!rf.b := b
!create ff : FailFail
!ff.b := b
?fr.oclIsEnabled()
?rf.oclIsEnabled()
?ff.oclIsEnabled()
?Tuple{fr = fr.oclIsEnabled(), rf = rf.oclIsEnabled(), ff = ff.oclIsEnabled()}
?let u : FailRun = oclUndefined(FailRun) in u.oclIsEnabled()
?b.x
step
step ff 1
step ff 2
step fr 1
step rf 2
step fr 2
?b.x
exit
