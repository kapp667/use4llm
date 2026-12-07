package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.ModelFactory;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests the declaration of a PlusCal process in a class: {@code process op()},
 * {@code fair process op()} and {@code fair+ process op()}. A model is loaded
 * from text, so a test sees what a user sees: a model with operations that are
 * or are not processes, or no model and an error text. What a process does when
 * the shell steps it is covered by the shell tests t216 to t225.
 *
 * The operation flags are read by name through reflection, so that this class
 * compiles, and the rest of the module's tests run, on a build that does not
 * have them yet.
 */
public class ProcessOperationTest extends TestCase {

    private static final String LOOP = String.join("\n",
            "model Loop",
            "class Counter",
            "attributes",
            "  n : Integer",
            "operations",
            "  bump()",
            "  begin",
            "    self.n := self.n + 1",
            "  end",
            "  twice() : Integer = 2",
            "end",
            "class Inc",
            "operations",
            "  fair process run()",
            "  begin",
            "    label A: goto A",
            "  end",
            "end",
            "class Strong",
            "operations",
            "  fair+ process go()",
            "  begin",
            "    label A: goto A",
            "  end",
            "end",
            "class Plain",
            "operations",
            "  process go()",
            "  begin",
            "    label A: goto A",
            "  end",
            "end",
            "");

    /** One broken class per rule; the line numbers below count the lines of this text. */
    private static final String BAD = String.join("\n",
            "model Bad",
            "",
            "class A",
            "operations",
            "  process withParam(x : Integer)",
            "  begin",
            "    label L: x := 1",
            "  end",
            "end",
            "",
            "class B",
            "operations",
            "  process withResult() : Integer",
            "  begin",
            "    label L: result := 1",
            "  end",
            "end",
            "",
            "class C",
            "operations",
            "  process noLabel()",
            "  begin",
            "    declare x : Integer;",
            "    x := 1",
            "  end",
            "end",
            "",
            "class D",
            "operations",
            "  process loop()",
            "  begin",
            "    declare x : Integer;",
            "    label L: x := 0;",
            "    while x < 2 do x := x + 1 end",
            "  end",
            "end",
            "",
            "class E",
            "operations",
            "  process branch()",
            "  begin",
            "    declare x : Integer;",
            "    label L: if true then label M: x := 1 end;",
            "    x := 2",
            "  end",
            "end",
            "",
            "class F",
            "operations",
            "  process forLabel()",
            "  begin",
            "    declare x : Integer;",
            "    label L: for i in Set{1, 2} do label M: x := i end",
            "  end",
            "end",
            "",
            "class G",
            "operations",
            "  process one()",
            "  begin",
            "    label L: goto L",
            "  end",
            "  process two()",
            "  begin",
            "    label L: goto L",
            "  end",
            "end",
            "");

    private boolean oldExplicit;

    @Override
    protected void setUp() {
        oldExplicit = Options.explicitVariableDeclarations;
        Options.explicitVariableDeclarations = true;
    }

    @Override
    protected void tearDown() {
        Options.explicitVariableDeclarations = oldExplicit;
    }

    private final StringWriter errors = new StringWriter();

    private MModel load(String text, String fileName) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(text, fileName, new PrintWriter(errors), new ModelFactory());
    }

    private static Object flag(MOperation op, String method) throws Exception {
        return MOperation.class.getMethod(method).invoke(op);
    }

    private MOperation operation(MModel model, String cls, String name) {
        MOperation op = model.getClass(cls).operation(name, false);
        assertNotNull("operation " + cls + "::" + name, op);
        return op;
    }

    public void testProcessOperationsAreFlaggedWithTheirFairness() throws Exception {
        MModel model = load(LOOP, "loop.use");
        assertNotNull("USE said: " + errors, model);
        assertEquals(Boolean.TRUE, flag(operation(model, "Inc", "run"), "isProcess"));
        assertEquals("weak", flag(operation(model, "Inc", "run"), "processFairness"));
        assertEquals(Boolean.TRUE, flag(operation(model, "Strong", "go"), "isProcess"));
        assertEquals("strong", flag(operation(model, "Strong", "go"), "processFairness"));
        assertEquals(Boolean.TRUE, flag(operation(model, "Plain", "go"), "isProcess"));
        assertEquals("none", flag(operation(model, "Plain", "go"), "processFairness"));
    }

    public void testOtherOperationsAreNotProcesses() throws Exception {
        MModel model = load(LOOP, "loop.use");
        assertNotNull("USE said: " + errors, model);
        for (String name : new String[] {"bump", "twice"}) {
            MOperation op = operation(model, "Counter", name);
            assertEquals(Boolean.FALSE, flag(op, "isProcess"));
            assertNull(flag(op, "processFairness"));
        }
    }

    private void assertRefused(String fragment) {
        assertNull("the model must be refused", load(BAD, "bad.use"));
        assertTrue("error must contain " + fragment + ", but was: " + errors, errors.toString().contains(fragment));
    }

    public void testProcessCannotHaveParameters() {
        assertRefused("bad.use:5:10: Process operation `withParam' cannot have parameters.");
    }

    public void testProcessCannotHaveResultType() {
        assertRefused("bad.use:13:10: Process operation `withResult' cannot have a result type.");
    }

    public void testProcessBodyMustStartWithLabel() {
        assertRefused("bad.use:21:10: In process operation `noLabel': "
                + "the body of a process operation must start with a label.");
    }

    public void testWhileInProcessMustBeLabelled() {
        assertRefused("bad.use:30:10: In process operation `loop': "
                + "a while loop in a process body must be labelled.");
    }

    public void testStatementAfterIfHoldingALabelMustBeLabelled() {
        assertRefused("bad.use:40:10: In process operation `branch': "
                + "the statement after an if that holds a label or a goto must be labelled.");
    }

    public void testForLoopInProcessCannotHoldLabel() {
        assertRefused("bad.use:50:10: In process operation `forLabel': "
                + "a for loop in a process body cannot hold a label or a goto; use a while loop.");
    }

    public void testClassHasOnlyOneProcessOperation() {
        assertRefused("bad.use:59:10: Class `G' has more than one process operation: `two' and `one'.");
        assertTrue("error must name the other operation too, but was: " + errors,
                errors.toString().contains("bad.use:63:10: Class `G' has more than one process operation: `one' and `two'."));
    }

    public void testProcessAndFairStayOrdinaryNames() {
        String text = String.join("\n",
                "model Names",
                "class N",
                "attributes",
                "  process : Integer",
                "  fair : Integer",
                "operations",
                "  process(x : Integer) : Integer = x + 1",
                "  fair() : Integer = 2",
                "end",
                "");
        MModel model = load(text, "names.use");
        assertNotNull("USE said: " + errors, model);
        assertEquals(Boolean.FALSE, flagOrFalse(model.getClass("N").operation("process", false)));
    }

    /** False for a build without the flag: a plain operation is no process anywhere. */
    private static Object flagOrFalse(MOperation op) {
        try {
            return flag(op, "isProcess");
        } catch (Exception e) {
            return Boolean.FALSE;
        }
    }
}
