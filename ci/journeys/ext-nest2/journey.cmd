!create a : A
!set a.v := Set{Set{1}}
check
mv -config objExtraction:=on
mv -validate nest2.properties
? A.allInstances()->collect(x | x.v)
info state
check
exit
