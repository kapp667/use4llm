package org.tzi.use.parser;

import junit.framework.TestCase;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.parser.ocl.OCLCompiler;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MMPrintVisitor;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.ocl.expr.EvalNode;
import org.tzi.use.uml.ocl.expr.Evaluator;
import org.tzi.use.uml.ocl.expr.ExpNavigation;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.sys.MSystem;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests that USE shows an expression as it was written and evaluated: a printed model and the
 * evaluation browser keep {@code @pre}, the source role and the qualifier values. The failure
 * messages of postconditions are pinned by the ShellIT pairs t266 to t268.
 */
public class PrintedExpressionTest extends TestCase {

    private static String model(String postcondition) {
        return "model Pre\n" +
                "constants\n" +
                "  K : Integer\n" +
                "class A\n" +
                "attributes\n" +
                "  x : Integer\n" +
                "  t : Tuple(n:Integer)\n" +
                "operations\n" +
                "  twice() : Integer = self.x * 2\n" +
                "  run()\n" +
                "    begin end\n" +
                "    post P: " + postcondition + "\n" +
                "end\n";
    }

    private final StringWriter errors = new StringWriter();

    private MModel loadOk(String text) {
        errors.getBuffer().setLength(0);
        MModel model = USECompiler.compileSpecification(text, "test", new PrintWriter(errors), new ModelFactory());
        assertNotNull("model must load, but USE said: " + errors, model);
        return model;
    }

    private static String printed(MModel model) {
        StringWriter out = new StringWriter();
        PrintWriter pw = new PrintWriter(out);
        model.processWithVisitor(new MMPrintVisitor(pw));
        pw.flush();
        return out.toString().replace("\r\n", "\n");
    }

    private void assertPrints(String postcondition, String expected) {
        String text = printed(loadOk(model(postcondition)));
        assertTrue("`" + expected + "' must be printed, but USE printed: " + text, text.contains(expected));
    }

    public void testAnObjectByUseIdAtPreIsPrinted() {
        assertPrints("A.byUseId('a1')@pre.isUndefined", "A.byUseId('a1')@pre.isUndefined()");
    }

    public void testATuplePartKeepsAtPre() {
        assertPrints("self.t.n@pre = 2", "self.t.n@pre");
    }

    public void testAConstantKeepsAtPre() {
        assertPrints("K@pre = 5", "K@pre");
    }

    public void testAnOperationCalledOnACollectionKeepsAtPre() {
        assertPrints("A.allInstances.twice@pre() = Bag{6}", "$e.twice@pre()");
    }

    /** A is a subclass of the class at one end, so `self.r' needs the source role. */
    public void testTheSourceRoleOfASubclassIsPrinted() {
        String once = printed(loadOk(
                "model Sub\n" +
                "class S end\n" +
                "class A < S\n" +
                "operations\n" +
                "  go()\n" +
                "    begin end\n" +
                "    post Sub: self.r[a1]@pre->isEmpty\n" +
                "end\n" +
                "class B end\n" +
                "association R between\n" +
                "  A[*] role a1\n" +
                "  S[*] role a2\n" +
                "  B[*] role r\n" +
                "end\n"));
        assertTrue(once, once.contains("self.r[a1]@pre->isEmpty()"));
        assertEquals(once, printed(loadOk(once)));
    }

    public void testTheEvaluationBrowserShowsTheQualifier() throws Exception {
        MModel model = loadOk(
                "model Q\n" +
                "class A end\n" +
                "class B end\n" +
                "association Q between\n" +
                "  A[*] role qa qualifier (s : String)\n" +
                "  B[*] role q\n" +
                "end\n");
        UseSystemApi api = UseSystemApi.create(model, false);
        api.createObject("A", "a1");
        MSystem system = api.getSystem();
        Expression expression = OCLCompiler.compileExpression(model, system.state(), "a1.q['k']->size()",
                "<input>", new PrintWriter(errors), system.varBindings());
        assertNotNull(errors.toString(), expression);
        Evaluator evaluator = new Evaluator(true);
        evaluator.eval(expression, system.state(), system.varBindings());

        EvalNode navigation = nodeOfNavigation(evaluator.getEvalNodeRoot());

        assertNotNull("the evaluation tree must hold the navigation", navigation);
        String shown = navigation.getExpressionString(false);
        assertTrue(shown, shown.contains("['k']"));
    }

    private static EvalNode nodeOfNavigation(EvalNode node) {
        if (node.getExpression() instanceof ExpNavigation) {
            return node;
        }
        for (EvalNode child : node.children()) {
            EvalNode found = nodeOfNavigation(child);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
