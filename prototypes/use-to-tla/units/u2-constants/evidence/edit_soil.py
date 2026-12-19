p='$SCRATCH/u2/work/use/use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTStatement.java'
s=open(p,newline='').read()
nl='\r\n' if '\r\n' in s else '\n'
old="			if (!symbolTable.contains(name)) {"+nl+"				throw new CompilationFailedException(this, \"Variable \""
new=("			if (!symbolTable.contains(name)) {"+nl+
"				// a model constant is not a variable: OCL compiles it to ExpConstant"+nl+
"				if (context.model() != null && context.model().constantType(name) != null) {"+nl+
"					continue;"+nl+
"				}"+nl+
"				throw new CompilationFailedException(this, \"Variable \"")
assert old in s
s=s.replace(old,new,1)
open(p,'w',newline='').write(s)
print('ok')
