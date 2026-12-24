package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MMPrintVisitor;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.NullPrintWriter;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests the SOIL statement {@code goto L}: control moves to the statement
 * labelled {@code L} in the same operation body. A model is loaded from text,
 * so a test sees what a user sees: a model and its behaviour, or no model and
 * an error text.
 */
public class GotoStatementTest extends TestCase {

    private static final String HEAD =
            "model M\n" +
            "class C\n" +
            "attributes\n" +
            "  n : Integer\n" +
            "operations\n";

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

    private MModel load(String text) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(text, "test", new PrintWriter(errors), new ModelFactory());
    }

    private MModel loadOk(String text) {
        MModel model = load(text);
        assertNotNull("model must load, but USE said: " + errors, model);
        return model;
    }

    private static String body(String name, String statements) {
        return "  " + name + "()\n  begin\n    " + statements + "\n  end\n";
    }

    private void assertLoadError(String text, String... fragments) {
        MModel model = load(text);
        assertNull("the model must be refused", model);
        String out = errors.toString();
        assertTrue("error must say the operation could not be compiled: " + out,
                out.contains("Could not compile soil defined operation"));
        for (String fragment : fragments) {
            assertTrue("error must contain " + fragment + ", but was: " + out, out.contains(fragment));
        }
        assertTrue("error must carry a file:line:col: prefix: " + out,
                java.util.regex.Pattern.compile("test:\\d+:\\d+: ").matcher(out).find());
    }

    /** Runs {@code c.op()} on a fresh object with n = start and returns the value of c.n. */
    private String run(String modelText, String op, int start) throws Exception {
        UseSystemApi api = UseSystemApi.create(loadOk(modelText), false);
        api.createObject("C", "c");
        api.setAttributeValue("c", "n", Integer.toString(start));
        MSystem system = api.getSystem();
        MStatement call = SoilCompiler.compileStatement(system.model(), system.state(),
                system.getVariableEnvironment(), "c." + op + "()", "<input>", NullPrintWriter.getInstance(), false);
        assertNotNull("c." + op + "() must compile", call);
        assertTrue("c." + op + "() must run", system.execute(call).wasSuccessfull());
        return api.evaluate("c.n").toString();
    }

    // 1: forward jump skips a statement
    public void testForwardJumpSkipsAStatement() throws Exception {
        String model = HEAD + body("op", "self.n := 1; goto L; self.n := 99; label L: self.n := self.n + 1") + "end\n";
        assertEquals("2", run(model, "op", 0));
    }

    // 2: backward jump makes a loop
    public void testBackwardJumpLoopsUntilTheConditionFails() throws Exception {
        String model = HEAD + body("op",
                "self.n := 0; label Top: self.n := self.n + 1; if self.n < 3 then goto Top end") + "end\n";
        assertEquals("3", run(model, "op", 7));
    }

    // 3: from inside a while to a label on the while and to a label after it
    public void testGotoOutOfAndBackToAWhile() throws Exception {
        String model = HEAD + body("op",
                "self.n := 0;\n" +
                "    label Top: while self.n < 10 do\n" +
                "      self.n := self.n + 1;\n" +
                "      if self.n = 2 then goto Top end;\n" +
                "      if self.n = 5 then goto Out end\n" +
                "    end;\n" +
                "    self.n := 100;\n" +
                "    label Out: self.n := self.n * 2") + "end\n";
        assertEquals("10", run(model, "op", 0));
    }

    // 4: jump into an if branch whose condition is false
    public void testJumpIntoAnIfBranchRunsTheRestOfTheBranchAndTheStatementsAfterTheIf() throws Exception {
        String model = HEAD + body("op",
                "self.n := 0; goto In;\n" +
                "    if false then self.n := 50; label In: self.n := self.n + 7 end;\n" +
                "    self.n := self.n * 2") + "end\n";
        assertEquals("14", run(model, "op", 0));
    }

    // 5: jump into a while body, then the condition is re-tested
    public void testJumpIntoAWhileBodyRetestsTheCondition() throws Exception {
        String model = HEAD + body("op",
                "self.n := 10; goto In;\n" +
                "    while self.n < 13 do self.n := self.n + 100; label In: self.n := self.n + 1 end") + "end\n";
        assertEquals("112", run(model, "op", 0));
    }

    // 6: a skipped assignment leaves a declared local undefined
    public void testSkippedAssignmentLeavesTheLocalUndefined() throws Exception {
        String model = HEAD + body("op",
                "declare x : Integer; goto E; x := 5; label E: self.n := x") + "end\n";
        assertEquals("null", run(model, "op", 3));
    }

    // 7
    public void testUnknownLabelIsRefusedAtTheGoto() {
        assertLoadError(HEAD + body("a", "self.n := 1;\n    goto Nowhere") + "end\n",
                "`a()'", "Unknown label `Nowhere' in goto");
        assertTrue(errors.toString(), errors.toString().contains("test:9:4: Unknown label"));
    }

    // 8
    public void testLabelOfAnotherOperationIsUnknown() {
        assertLoadError(HEAD + body("a", "label A: self.n := 1") + body("b", "goto A") + "end\n",
                "`b()'", "Unknown label `A' in goto");
    }

    // 9
    public void testJumpIntoAForLoopIsRefused() {
        assertLoadError(HEAD + body("a",
                "goto In;\n    for i in Set{1, 2} do\n      label In: self.n := i\n    end") + "end\n",
                "goto `In' cannot jump into a for loop or a nested block with declarations");
    }

    public void testJumpIntoANestedBlockWithDeclarationsIsRefused() {
        assertLoadError(HEAD + body("a",
                "goto In;\n    begin\n      declare y : Integer;\n      label In: self.n := 1\n    end") + "end\n",
                "goto `In' cannot jump into a for loop or a nested block with declarations");
    }

    // the label of the body's own declarations is reachable: only nested blocks are refused
    public void testJumpWithinTheBodyThatDeclaresLocalsIsAccepted() {
        loadOk(HEAD + body("a", "declare x : Integer; goto E; x := 5; label E: self.n := 1") + "end\n");
    }

    // 11: the keyword stays a name (control: passes before the change)
    public void testGotoStaysUsableAsAName() throws Exception {
        String model = "model M\nclass C\nattributes\n  goto : Integer\n  n : Integer\n" +
                "operations\n  goto2(x : Integer) : Integer = x + 1\n" +
                "  op()\n  begin\n    declare goto : Integer;\n    goto := 3;\n    self.goto := goto\n  end\nend\n";
        UseSystemApi api = UseSystemApi.create(loadOk(model), false);
        api.createObject("C", "c");
        MSystem system = api.getSystem();
        MStatement call = SoilCompiler.compileStatement(system.model(), system.state(),
                system.getVariableEnvironment(), "c.op()", "<input>", NullPrintWriter.getInstance(), false);
        assertNotNull(call);
        assertTrue(system.execute(call).wasSuccessfull());
        assertEquals("3", api.evaluate("c.goto").toString());
    }

    // 13: printing
    public void testPrintingShowsTheGotoOnItsOwnLine() {
        MModel model = loadOk(HEAD + body("a", "self.n := 1;\n    goto L;\n    label L: self.n := 3") + "end\n");
        StringWriter out = new StringWriter();
        PrintWriter pw = new PrintWriter(out);
        model.processWithVisitor(new MMPrintVisitor(pw));
        pw.flush();
        String printed = out.toString().replace("\r\n", "\n");
        assertTrue(printed, printed.contains("\n      goto L;\n"));
    }
}
