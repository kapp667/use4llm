!c := new C
!c.n := 1
!c.okStep()
?c.n
!c.badStep()
?c.n
info opstack
!c.n := 5; c.badStep(); c.n := 7
?c.n
!c.undefStep()
?c.n
info opstack
!assert c.n = 2
!assert c.n = 3, 'shell message'
!assert 3
?c.n
!assert := 3
?assert
?c.n
?'command file continues'
info model
exit
