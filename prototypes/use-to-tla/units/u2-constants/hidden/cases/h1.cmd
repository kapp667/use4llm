constants S = 'hi', P = Set{1, 2, 3}, Flag = true
?S.size()
?P->sum()
!create b : Box
!b.v := 2
?b.tag()
?b.room()
check
!b.v := 9
check
