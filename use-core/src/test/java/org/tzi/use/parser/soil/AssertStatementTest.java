package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MMPrintVisitor;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemException;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.uml.sys.soil.MStatement;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests the SOIL statement {@code assert cond [, 'msg']}. It does nothing when the
 * condition is true, and stops the run with an explicit error when the condition is
 * false or undefined. The failure takes the path of every other failing statement:
 * the whole shell command is undone and the call is popped. Models and statements
 * are compiled from text, so a test sees what a user sees. The numbers C1 to C16
 * are the claims of the specification.
 */
public class AssertStatementTest extends TestCase {

    private static final String ASRT_MODEL =
            "model A\n" +
            "class C\n" +
            "attributes\n" +
            "  n : Integer init: 0\n" +
            "operations\n" +
            "  okStep()\n" +
            "  begin\n" +
            "    self.n := self.n + 1;\n" +
            "    assert self.n > 0;\n" +
            "    self.n := self.n + 1\n" +
            "  end\n" +
            "  badStep()\n" +
            "  begin\n" +
            "    self.n := 100;\n" +
            "    assert self.n < 0, 'n must be negative';\n" +
            "    self.n := 200\n" +
            "  end\n" +
            "  undefStep()\n" +
            "  begin\n" +
            "    declare d : C;\n" +
            "    self.n := 100;\n" +
            "    assert d.n > 0;\n" +
            "    self.n := 200\n" +
            "  end\n" +
            "  inIf(b : Boolean)\n" +
            "  begin\n" +
            "    if b then assert self.n = 99, 'in if' else self.n := self.n + 10 end\n" +
            "  end\n" +
            "  inWhile()\n" +
            "  begin\n" +
            "    while self.n < 3 do\n" +
            "      self.n := self.n + 1;\n" +
            "      assert self.n <> 2, 'in while'\n" +
            "    end\n" +
            "  end\n" +
            "end\n";

    /** A model without any assert, for the claims about the shell. */
    private static final String SIMPLE_MODEL =
            "model A\n" +
            "class C\n" +
            "attributes\n" +
            "  n : Integer init: 0\n" +
            "end\n";

    private boolean oldExplicit;

    @Override
    protected void setUp() {
        oldExplicit = Options.explicitVariableDeclarations;
        // the default of USE, as in a user's session
        Options.explicitVariableDeclarations = true;
    }

    @Override
    protected void tearDown() {
        Options.explicitVariableDeclarations = oldExplicit;
    }

    private final StringWriter errors = new StringWriter();

    private MModel load(String text, String name) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(text, name, new PrintWriter(errors), new ModelFactory());
    }

    private MModel loadOk(String text) {
        MModel model = load(text, "test");
        assertNotNull("model must load, but USE said: " + errors, model);
        return model;
    }

    private UseSystemApi api;
    private MSystem system;

    /** Loads the model and creates the object `c` of class C, as the shell does for `!new C('c')`. */
    private void start(String modelText) throws Exception {
        start(modelText, "C", "c");
    }

    private void start(String modelText, String className, String objectName) throws Exception {
        api = UseSystemApi.create(loadOk(modelText), false);
        system = api.getSystem();
        String create = "new " + className + "('" + objectName + "')";
        assertTrue(create + " must run", run(create).wasSuccessfull());
    }

    private MStatement compile(String input) {
        errors.getBuffer().setLength(0);
        return SoilCompiler.compileStatement(system.model(), system.state(), system.getVariableEnvironment(),
                input, "<input>", new PrintWriter(errors, true), false);
    }

    /** Compiles and runs one shell command. */
    private StatementEvaluationResult run(String input) throws Exception {
        MStatement statement = compile(input);
        assertNotNull("`" + input + "' must compile, but USE said: " + errors, statement);
        return system.execute(statement);
    }

    /** Runs a command that must fail. Returns the text the shell prints after `Error: `. */
    private String failureOf(String input) throws Exception {
        MStatement statement = compile(input);
        assertNotNull("`" + input + "' must compile, but USE said: " + errors, statement);
        try {
            system.execute(statement);
        } catch (MSystemException e) {
            return e.getMessage().replace("\r\n", "\n");
        }
        fail("`" + input + "' must fail");
        return null;
    }

    /** Evaluates an OCL expression in the current state of the system. */
    private String value(String expression) throws Exception {
        return api.evaluate(expression).toString();
    }

    private String printed(MModel model) {
        StringWriter out = new StringWriter();
        PrintWriter pw = new PrintWriter(out);
        model.processWithVisitor(new MMPrintVisitor(pw));
        pw.flush();
        return out.toString().replace("\r\n", "\n");
    }

    private static String trimLineEnds(String s) {
        return s.replaceAll("[ \t]+\n", "\n");
    }

    // C1: a true condition changes nothing
    public void testTrueConditionChangesNothing() throws Exception {
        String head = "model S\nclass C\nattributes\n  n : Integer init: 0\noperations\n  okStep()\n  begin\n";
        String stepsWithout =
                "    self.n := self.n + 1;\n" +
                "    if self.n > 0 then self.n := self.n else self.n := 0 end;\n" +
                "    self.n := self.n + 1\n";
        String stepsWith =
                "    self.n := self.n + 1;\n" +
                "    assert self.n > 0, 'n is positive';\n" +
                "    if self.n > 0 then assert self.n >= 1 else self.n := 0 end;\n" +
                "    self.n := self.n + 1\n";
        String tail = "  end\nend\n";

        start(head + stepsWithout + tail);
        assertTrue(run("c.okStep()").wasSuccessfull());
        assertTrue(run("c.okStep()").wasSuccessfull());
        String without = value("c.n") + "/" + system.getCallStack().size();

        start(head + stepsWith + tail);
        StatementEvaluationResult first = run("c.okStep()");
        assertTrue("a true assert must let the call succeed", first.wasSuccessfull());
        assertTrue(run("c.okStep()").wasSuccessfull());
        assertEquals(without, value("c.n") + "/" + system.getCallStack().size());
        assertEquals("4/0", without);
    }

    // C2
    public void testTrueConditionInABodyLetsTheRunContinue() throws Exception {
        start(ASRT_MODEL);
        assertTrue(run("c.okStep()").wasSuccessfull());
        assertEquals("2", value("c.n"));
    }

    // C3
    public void testFalseConditionWithMessageFailsAndUndoesTheCall() throws Exception {
        start(ASRT_MODEL);
        run("c.okStep()");
        String message = failureOf("c.badStep()");
        assertEquals("Assertion `(self.n < 0)' is false.\n  n must be negative", message);
        assertEquals("the earlier self.n := 100 is undone", "2", value("c.n"));
        assertEquals("no active operations", 0, system.getCallStack().size());
    }

    // C4
    public void testFailedAssertUndoesTheWholeShellCommand() throws Exception {
        start(ASRT_MODEL);
        run("c.okStep()");
        String message = failureOf("c.n := 5; c.badStep(); c.n := 7");
        assertEquals("Assertion `(self.n < 0)' is false.\n  n must be negative", message);
        assertEquals("2", value("c.n"));
    }

    // C5
    public void testUndefinedConditionFails() throws Exception {
        start(ASRT_MODEL);
        run("c.okStep()");
        String message = failureOf("c.undefStep()");
        assertEquals("Assertion `(d.n > 0)' is undefined.", message);
        assertEquals("2", value("c.n"));
        assertEquals(0, system.getCallStack().size());
    }

    // C6
    public void testAssertInABranchThatDoesNotRunIsNotChecked() throws Exception {
        start(ASRT_MODEL);
        run("c.okStep()");
        assertTrue(run("c.inIf(false)").wasSuccessfull());
        assertEquals("12", value("c.n"));
    }

    // C7
    public void testAssertInARunningIfBranchFails() throws Exception {
        start(ASRT_MODEL);
        run("c.okStep()");
        run("c.inIf(false)");
        String message = failureOf("c.inIf(true)");
        assertEquals("Assertion `(self.n = 99)' is false.\n  in if", message);
        assertEquals("12", value("c.n"));
    }

    // C8
    public void testAssertInAWhileBodyFailsAndUndoesEveryIteration() throws Exception {
        start(ASRT_MODEL);
        String message = failureOf("c.inWhile()");
        assertEquals("Assertion `(self.n <> 2)' is false.\n  in while", message);
        assertEquals("every iteration is undone", "0", value("c.n"));
    }

    // C9
    public void testAssertInTheShell() throws Exception {
        start(SIMPLE_MODEL);
        assertTrue("a true assert prints and changes nothing", run("assert c.n = 0").wasSuccessfull());
        assertEquals("Assertion `(c.n = 3)' is false.\n  shell message",
                failureOf("assert c.n = 3, 'shell message'"));
        assertTrue(run("assert c.n = 0; c.n := 4").wasSuccessfull());
        assertEquals("4", value("c.n"));
        assertEquals("Assertion `(c.n = 5)' is false.", failureOf("assert(c.n = 5)"));
        assertEquals("4", value("c.n"));
    }

    // C10
    public void testNonBooleanConditionInTheShellIsRefused() throws Exception {
        start(SIMPLE_MODEL);
        assertNull(compile("assert c.n"));
        assertTrue("error must say the type, but was: " + errors,
                errors.toString().contains("<input>:1:0: Assertion condition must be of Boolean type, found Integer."));
    }

    // C11
    public void testNonBooleanConditionInAModelFailsToLoad() {
        MModel model = load(
                "model NB\n" +
                "class C\n" +
                "attributes\n" +
                "  n : Integer init: 0\n" +
                "operations\n" +
                "  bad()\n" +
                "  begin\n" +
                "    assert self.n, 'not Boolean'\n" +
                "  end\n" +
                "end\n", "nb.use");
        assertNull("the model must be refused", model);
        String out = errors.toString();
        assertTrue("error must name the operation: " + out,
                out.contains("Could not compile soil defined operation `bad()'"));
        assertTrue("error must carry the position and the type: " + out,
                out.contains("nb.use:8:4: Assertion condition must be of Boolean type, found Integer."));
    }

    // C12
    public void testMessageMustBeAStringLiteral() throws Exception {
        start(SIMPLE_MODEL);
        run("assert true, 'a'");
        assertNull(compile("assert true, 'a' + 'b'"));
        assertTrue("USE must stop at the plus: " + errors, errors.toString().contains("line 1:17 missing EOF at '+'"));
        assertNull(compile("assert true, 3"));
        assertTrue("USE must expect a string: " + errors,
                errors.toString().contains("line 1:13 mismatched input '3' expecting STRING"));
        assertEquals("0", value("c.n"));
    }

    // C14: `assert` stays usable as a name (a control: this passes before the statement exists)
    public void testAssertStaysUsableAsAName() throws Exception {
        start(
                "model Kw\n" +
                "class K\n" +
                "attributes\n" +
                "  assert : Integer init: 0\n" +
                "operations\n" +
                "  assert(x : Integer) : Integer = x + 1\n" +
                "  setAssert(x : Integer)\n" +
                "  begin\n" +
                "    self.assert := x\n" +
                "  end\n" +
                "  run()\n" +
                "  begin\n" +
                "    declare assert : Integer;\n" +
                "    assert := 4;\n" +
                "    self.assert := assert;\n" +
                "    self.assert := self.assert(self.assert);\n" +
                "    self.setAssert(self.assert + 1)\n" +
                "  end\n" +
                "end\n", "K", "a");
        assertTrue(run("a.run()").wasSuccessfull());
        assertEquals("6", value("a.assert"));
        assertTrue(run("assert := 9").wasSuccessfull());
        assertEquals("9", value("assert"));
        assertTrue(run("assert := a").wasSuccessfull());
        assertTrue(run("assert.setAssert(40)").wasSuccessfull());
        assertEquals("40", value("a.assert"));
        assertTrue(run("assert.assert := 41").wasSuccessfull());
        assertEquals("41", value("a.assert"));
        assertEquals("2", value("assert.assert(1)"));
    }

    // C15: another run-time failure does not change (a control)
    public void testOtherRunTimeFailureIsUnchanged() throws Exception {
        start(
                "model Fail\n" +
                "class C\n" +
                "attributes\n" +
                "  n : Integer init: 0\n" +
                "operations\n" +
                "  stepUndef()\n" +
                "  begin\n" +
                "    declare d : C;\n" +
                "    self.n := 1;\n" +
                "    d.n := 2;\n" +
                "    self.n := 3\n" +
                "  end\n" +
                "end\n");
        assertEquals("The value of expression `d' is undefined.", failureOf("c.stepUndef()"));
        assertEquals("0", value("c.n"));
        assertEquals(0, system.getCallStack().size());
    }

    // C16: the printed layout, and the printed model loads and runs like the original
    private static final String PRINTED_OK_STEP =
            "    begin\n" +
            "      self.n := (self.n + 1);\n" +
            "      assert (self.n > 0);\n" +
            "      self.n := (self.n + 1);\n" +
            "    end\n";

    private static final String PRINTED_BAD_STEP =
            "    begin\n" +
            "      self.n := 100;\n" +
            "      assert (self.n < 0), 'n must be negative';\n" +
            "      self.n := 200;\n" +
            "    end\n";

    private static final String PRINTED_IN_IF =
            "      if b then\n" +
            "        assert (self.n = 99), 'in if'\n" +
            "      else\n" +
            "        self.n := (self.n + 10)\n" +
            "      end\n";

    public void testInfoModelPrintsEachAssertAtTheIndentOfItsStatement() {
        String actual = trimLineEnds(printed(loadOk(ASRT_MODEL)));
        for (String expected : new String[] {PRINTED_OK_STEP, PRINTED_BAD_STEP, PRINTED_IN_IF}) {
            assertTrue("printed model must contain:\n" + expected + "\nbut was:\n" + actual, actual.contains(expected));
        }
    }

    public void testPrintedModelReloadsIsAFixedPointAndRunsLikeTheOriginal() throws Exception {
        String once = printed(loadOk(ASRT_MODEL));
        MModel reloaded = load(once, "printed.use");
        assertNotNull("the printed model must load, but USE said: " + errors, reloaded);
        assertEquals(once, printed(reloaded));

        start(once);
        assertTrue(run("c.okStep()").wasSuccessfull());
        assertEquals("2", value("c.n"));
        assertEquals("Assertion `(self.n < 0)' is false.\n  n must be negative", failureOf("c.badStep()"));
        assertEquals("2", value("c.n"));
    }
}
