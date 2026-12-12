!create a : A
!set a.v := Set{}
check
mv -config objExtraction:=on
mv -validate empty.properties
? A.allInstances()->collect(x | x.v)
info state
check
exit
