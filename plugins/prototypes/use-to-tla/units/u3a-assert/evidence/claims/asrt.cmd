!new C('c')
!c.okStep()
?c.n
!c.badStep()
?c.n
info opstack
!c.n := 5; c.badStep(); c.n := 7
?c.n
!c.undefStep()
?c.n
!c.inIf(false)
?c.n
!c.inIf(true)
?c.n
!c.n := 0
!c.inWhile()
?c.n
!assert c.n = 0
!assert c.n = 3, 'shell message'
!assert c.n = 0; c.n := 4
?c.n
!assert c.n
!assert true, 'a' + 'b'
!assert true, 3
!assert(c.n = 5)
?'command file continues'
