!new C('c')
!c.stepUndef()
?c.n
info opstack
!c.n := 5; c.stepUndef(); c.n := 7
?c.n
?'command file continues'
