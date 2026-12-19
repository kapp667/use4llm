!create a : A
!set a.v := Set{Color::green}
check
mv -config objExtraction:=on
mv -validate enum.properties
? A.allInstances()->collect(x | x.v)
info state
check
exit
