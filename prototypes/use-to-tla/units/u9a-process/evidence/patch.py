#!/usr/bin/env python3
# patch.py <root>: applies the tried U9a change to a copy of the fork, keeping each file's line endings.
import sys, re
root = sys.argv[1]
J = root + '/use-core/src/main/java/org/tzi/use/'

def patch(path, pairs):
    raw = open(path, 'rb').read().decode('utf-8')
    crlf = '\r\n' in raw
    text = raw.replace('\r\n', '\n')
    for old, new in pairs:
        if callable(old):
            text = old(text)
            continue
        if text.count(old) != 1:
            sys.exit('%s: %d matches for %r' % (path, text.count(old), old[:60]))
        text = text.replace(old, new)
    if crlf:
        text = text.replace('\n', '\r\n')
    open(path, 'wb').write(text.encode('utf-8'))

def before_last_brace(members):
    def f(text):
        i = text.rstrip().rfind('}')
        return text[:i] + members + text[i:]
    return f

patch(J + 'uml/sys/soil/MLabelledStatement.java', [
    ('\t\tfStatement = statement;\n',
     '\t\tfStatement = statement;\n\t\tif (statement instanceof MWhileStatement) {\n\t\t\t((MWhileStatement) statement).setLabel(name);\n\t\t}\n'),
    ('throws EvaluationFailedException {\n\t\treturn fStatement.execute(context, result);',
     'throws EvaluationFailedException {\n\t\tif (MProcessStep.active(context)) {\n\t\t\tMProcessStep.yieldAt(fName);\n\t\t}\n\t\treturn fStatement.execute(context, result);'),
])

patch(J + 'uml/sys/soil/MWhileStatement.java', [
    ((lambda t: re.sub(r'fBody\.execute\(context, result\);(\s*)else',
                      r'{\n                fBody.execute(context, result);\n                yieldAtLabel(context);\n            }\1else', t, count=1)), None),
    ('\t\texecute(context, result);\n\t\treturn true;',
     '\t\tyieldAtLabel(context);\n\t\texecute(context, result);\n\t\treturn true;'),
    (before_last_brace(
        '\n\t/** The label on this loop, or null; in a process step each turn ends there. */\n'
        '\tprivate String fLabel;\n\n'
        '\tvoid setLabel(String label) {\n\t\tfLabel = label;\n\t}\n\n'
        '\tprivate void yieldAtLabel(SoilEvaluationContext context) {\n'
        '\t\tif (fLabel != null && MProcessStep.active(context)) {\n\t\t\tMProcessStep.yieldAt(fLabel);\n\t\t}\n\t}\n'), None),
])

patch(J + 'uml/sys/soil/MGotoStatement.java', [
    ('\t\tthrow new Jump(fName);',
     '\t\tif (MProcessStep.active(context)) {\n\t\t\tMProcessStep.yieldAt(fName);\n\t\t}\n\t\tthrow new Jump(fName);'),
])

patch(J + 'uml/sys/soil/MObjectOperationCallStatement.java', [
    ('        MStatement operationBody = operation.getStatement();\n',
     '        MStatement operationBody = operation.getStatement();\n'
     '        if (operation.isProcess()) {\n'
     '            throw new EvaluationFailedException("Operation `" + operation.cls().name() + "::" + operation.name()\n'
     '                    + "\' is the body of a process; run its steps with `step " + self.name() + "\'.");\n'
     '        }\n'),
])

patch(J + 'uml/mm/MOperation.java', [
    ('    private MStatement fStatement;\n',
     '    private MStatement fStatement;\n\n'
     '    /** For a process operation, its fairness: "none", "weak" or "strong"; null otherwise. */\n'
     '    private String fProcessFairness;\n\n'
     '    public boolean isProcess() {\n        return fProcessFairness != null;\n    }\n\n'
     '    public String processFairness() {\n        return fProcessFairness;\n    }\n\n'
     '    public void setProcess(String fairness) {\n        fProcessFairness = fairness;\n    }\n'),
])

patch(J + 'uml/mm/MMPrintVisitor.java', [
    ('        visitAnnotations(e);\n        indent(); \n        print(id(e.name()) + ',
     '        visitAnnotations(e);\n        indent(); \n'
     '        if (e.isProcess()) {\n'
     '            print(keyword(("weak".equals(e.processFairness()) ? "fair " : "strong".equals(e.processFairness()) ? "fair+ " : "") + "process") + " ");\n'
     '        }\n'
     '        print(id(e.name()) + '),
])

patch(J + 'parser/use/ASTOperation.java', [
    ('    private List<ASTVariableDeclaration> fParamList;\n',
     '    private List<ASTVariableDeclaration> fParamList;\n\n'
     '    /** For a process operation, its fairness: "none", "weak" or "strong"; null otherwise. */\n'
     '    private String fProcessFairness;\n\n'
     '    public void setProcess(String fairness) {\n        fProcessFairness = fairness;\n    }\n'),
    ('        fOperation.setPositionInModel( fName.getLine() );\n',
     '        fOperation.setPositionInModel( fName.getLine() );\n\n'
     '        if (fProcessFairness != null) {\n'
     '            String what = "Process operation " + StringUtil.inQuotes(fName.getText());\n'
     '            if (!fParamList.isEmpty()) {\n'
     '                throw new SemanticException(fName, what + " cannot have parameters.");\n'
     '            }\n'
     '            if (resultType != null) {\n'
     '                throw new SemanticException(fName, what + " cannot have a result type.");\n'
     '            }\n'
     '            if (fStatement == null) {\n'
     '                throw new SemanticException(fName, what + " needs a SOIL body (begin ... end).");\n'
     '            }\n'
     '            fOperation.setProcess(fProcessFairness);\n'
     '        }\n'),
    ('        \tfOperation.setStatement(genStatement(ctx));\n',
     '        \tfOperation.setStatement(genStatement(ctx));\n'
     '        \tif (fOperation.isProcess()) {\n'
     '        \t\tString error = org.tzi.use.uml.sys.soil.MProcessStep.checkBody(fOperation.getStatement());\n'
     '        \t\tif (error != null) {\n'
     '        \t\t\tthrow new SemanticException(fName, "In process operation " + StringUtil.inQuotes(fName.getText()) + ": " + error + ".");\n'
     '        \t\t}\n'
     '        \t\tif (fOperation.cls() instanceof org.tzi.use.uml.mm.MClass) {\n'
     '        \t\t\tfor (MOperation other : ((org.tzi.use.uml.mm.MClass) fOperation.cls()).allOperations()) {\n'
     '        \t\t\t\tif (other.isProcess() && !other.name().equals(fOperation.name())) {\n'
     '        \t\t\t\t\tthrow new SemanticException(fName, "Class " + StringUtil.inQuotes(fOperation.cls().name())\n'
     '        \t\t\t\t\t\t\t+ " has more than one process operation: " + StringUtil.inQuotes(other.name()) + " and "\n'
     '        \t\t\t\t\t\t\t+ StringUtil.inQuotes(fOperation.name()) + ".");\n'
     '        \t\t\t\t}\n'
     '        \t\t\t}\n'
     '        \t\t}\n'
     '        \t}\n'),
])

G = root + '/use-core/src/main/resources/grammars/base/'
patch(G + 'USEBase.gpart', [
    ('@init { boolean isConstructor = false; }\n:\n\tas = annotationSet\n    name = IDENT\n',
     '@init { boolean isConstructor = false; String fairness = null; }\n:\n\tas = annotationSet\n'
     '    ( (keyFair PLUS? keyProcess IDENT)=> keyFair { fairness = "weak"; } ( PLUS { fairness = "strong"; } )? )?\n'
     '    ( (keyProcess IDENT)=> keyProcess { if (fairness == null) fairness = "none"; } )?\n'
     '    name = IDENT\n'),
    ('      $n.setAnnotations($as.annotations);\n    }\n    (\n        ( EQUAL e = expression',
     '      $n.setAnnotations($as.annotations);\n      if (fairness != null) $n.setProcess(fairness);\n    }\n    (\n        ( EQUAL e = expression'),
    (before_last_brace(''), None) if False else (lambda t: t + '\n// process operation: [fair[+]] process op() begin ... end\n'
     '// `process\' and `fair\' stay ordinary identifiers: the rules apply only before an operation name.\n'
     'keyProcess:\n  {input.LT(1).getText().equals("process")}? IDENT ;\n\n'
     'keyFair:\n  {input.LT(1).getText().equals("fair")}? IDENT ;\n', None),
])
print('patched')
