!create a : A
!create b : A
!a.n := 2
!a.x := b
mv -config objExtraction:=on
mv -validate o.properties
info state
check
? a.n
? a.x
exit
