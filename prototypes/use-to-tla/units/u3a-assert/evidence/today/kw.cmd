!new K('a')
!a.run()
?a.assert
!assert := 9
?assert
!assert := a
!assert.setAssert(40)
?a.assert
!assert.assert := 41
?a.assert
?assert.assert(1)
