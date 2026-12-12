p='$SCRATCH/u2/work/use/use-core/src/main/resources/grammars/base/USEBase.gpart'
s=open(p,newline='').read()
nl='\r\n' if '\r\n' in s else '\n'
old="      | e=enumTypeDefinition { $n.addEnumTypeDef($e.n); }"
assert old in s
s=s.replace(old, old+nl+"      | constantsDefinition[$n]"+nl+"      | assumption[$n]",1)
anchor="/* ------------------------------------"+nl+"  enumTypeDefinition ::="
assert anchor in s
rules=("/* ------------------------------------"+nl+
"  constantsDefinition ::= \"constants\" { id \":\" type [ \";\" ] }"+nl+
"  assumption ::= \"assume\" id \":\" expression"+nl+
"*/"+nl+
"constantsDefinition[ASTModel model]"+nl+":"+nl+
"    keyConstants"+nl+
"    ( name=IDENT COLON t=type ( SEMI )? { $model.addConstant($name, $t.n); } )*"+nl+
"    ;"+nl+nl+
"assumption[ASTModel model]"+nl+":"+nl+
"    keyAssume name=IDENT COLON e=expression { $model.addAssumption($name, $e.n); }"+nl+
"    ;"+nl+nl)
s=s.replace(anchor, rules+anchor,1)
old="keyClass:"
assert old in s
s=s.replace(old,"keyConstants:"+nl+"  {input.LT(1).getText().equals(\"constants\")}? IDENT ;"+nl+nl+"keyAssume:"+nl+"  {input.LT(1).getText().equals(\"assume\")}? IDENT ;"+nl+nl+old,1)
open(p,'w',newline='').write(s)
print("ok", repr(nl))
