!create c : C
!c.store(2)
?c.await
!await := 5
?await
!c.await := await
?c.await
