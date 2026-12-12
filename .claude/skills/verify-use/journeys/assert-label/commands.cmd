!c := new C
!c.n := 1
!c.okStep()
?c.n
!c.step()
?c.n
info opstack
!label S: assert c.n = 2
!label T: assert c.n = 9, 'shell label'
?c.n
?'command file continues'
info model
exit
