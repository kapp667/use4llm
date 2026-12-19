!create a : A
!a.n := 2
!a.x := 1
!a.t := Tuple{k = 5}
mv -config objExtraction:=on
mv -validate p105ok.properties
info state
check
? a.n
? a.x
? a.t
exit
