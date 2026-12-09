!create a : A
!create b1 : B
!create b2 : B
!set a.v := Set{b1}
check
mv -config objExtraction:=on
mv -validate obj.properties
? A.allInstances()->collect(x | x.v)
info state
check
exit
