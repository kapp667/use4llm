package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.api.UseApiException;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.config.Options;
import org.tzi.use.parser.shell.ShellCommandCompiler;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.sys.MOperationCall;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemException;
import org.tzi.use.uml.sys.ppcHandling.ExpressionPPCHandler;
import org.tzi.use.uml.sys.ppcHandling.OpEnterOpExitPPCHandler;
import org.tzi.use.uml.sys.ppcHandling.SoilPPCHandler;
import org.tzi.use.uml.sys.soil.MEnterOperationStatement;
import org.tzi.use.uml.sys.soil.MExitOperationStatement;
import org.tzi.use.uml.sys.soil.MProcessStep;
import org.tzi.use.uml.sys.soil.MStatement;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a call that fails leaves the call stack of USE, and leaves no
 * variable frame and no half-applied statement behind. A test runs shell
 * commands and reads what a user reads: the exception, the values of
 * expressions, the open calls and whether the next command works.
 *
 * <p>Most failures here come from the query {@code q(0)}. Its precondition is
 * false, so USE refuses the query.</p>
 */
public class FailedCallStackTest extends TestCase {

    private static final String MODEL = String.join("\n",
            "model Paths",
            "dataType Pok",
            "operations",
            "  Pok(v : Integer)",
            "    pre nested: C.allInstances()->exists(c | c.q(0) > 0)",
            "end",
            "class C",
            "attributes",
            "  n : Integer",
            "operations",
            "  q(k : Integer) : Integer = k * 2",
            "    pre positive: k > 0",
            "  preThrows(k : Integer) : Integer = k",
            "    pre nested: self.q(k) > 0",
            "  bodyThrows() : Integer = self.q(0)",
            "  deep3() : Integer = self.deep2()",
            "  deep2() : Integer = self.bodyThrows()",
            "  loop2(k : Integer) : Integer = Set{1,2}->collect(i | self.loop2(k + i))->sum()",
            "    pre any: k > -1",
            "    post any2: result > -1",
            "  soilExpr()",
            "  begin",
            "    self.n := 5;",
            "    self.n := self.q(0)",
            "  end",
            "  soilRes() : Integer",
            "  begin",
            "    self.n := 5;",
            "    result := self.q(0)",
            "  end",
            "  outer()",
            "  begin",
            "    self.soilExpr()",
            "  end",
            "  preThrowsOp()",
            "  begin",
            "    self.n := 9",
            "  end",
            "    pre nested: self.q(0) > 0",
            "  postThrowsOp()",
            "  begin",
            "    self.n := 9",
            "  end",
            "    post nested: self.q(0) > 0",
            "  outerPre()",
            "  begin",
            "    self.preThrowsOp()",
            "  end",
            "  waitsBody()",
            "  begin",
            "    self.n := 1;",
            "    await self.n = 2;",
            "    self.n := 3;",
            "    self.n := self.q(0)",
            "  end",
            "  noResWaits() : Integer",
            "  begin",
            "    await self.n = 2;",
            "    self.n := 3",
            "  end",
            "  legacyPre()",
            "    pre nested: self.q(0) > 0",
            "  legacyFalse()",
            "    pre no: false",
            "  legacyPost()",
            "    post nested: self.q(0) > 0",
            "end",
            "class W",
            "attributes",
            "  n : Integer",
            "operations",
            "  safe(k : Integer) : Integer = k * 2",
            "    pre positive: k > 0",
            "  process run()",
            "  begin",
            "    label A: self.n := self.n + 1;",
            "    label B: self.n := self.n + 1",
            "  end",
            "end",
            "class P",
            "attributes",
            "  m : Integer",
            "operations",
            "  process run()",
            "  begin",
            "    label A: self.m := self.m + 1;",
            "    label B: self.m := self.m + 1",
            "  end",
            "end",
            "class B",
            "attributes",
            "  m : Integer",
            "  c : C",
            "operations",
            "  process run()",
            "  begin",
            "    label A: self.m := 1;",
            "    label B: self.m := 2; self.m := self.c.q(0);",
            "    label D: self.m := 3",
            "  end",
            "end",
            "class F",
            "attributes",
            "  m : Integer",
            "  c : C",
            "operations",
            "  process run()",
            "  begin",
            "    label A: self.m := 1; self.m := self.c.q(0);",
            "    label B: self.m := 2",
            "  end",
            "end",
            "class G",
            "attributes",
            "  m : Integer",
            "  c : C",
            "operations",
            "  process run()",
            "  begin",
            "    label A: await self.c.q(self.c.n) = 2;",
            "    self.m := 2",
            "  end",
            "end",
            "class H",
            "attributes",
            "  m : Integer",
            "  c : C",
            "operations",
            "  proc()",
            "  begin",
            "    label R: self.m := 1;",
            "    label S: self.m := self.c.q(0)",
            "  end",
            "  process run()",
            "  begin",
            "    label A: self.proc();",
            "    label B: self.m := 2",
            "  end",
            "end",
            "");

    private static final String REFUSED =
            "Precondition `positive' of operation call `C::q(self:c, k:0)' does not hold: (k > 0).";

    private boolean oldExplicit;

    private final StringWriter errors = new StringWriter();

    private UseSystemApi api;
    private MSystem system;

    @Override
    protected void setUp() throws Exception {
        oldExplicit = Options.explicitVariableDeclarations;
        Options.explicitVariableDeclarations = true;

        MModel model = USECompiler.compileSpecification(MODEL, "paths.use", new PrintWriter(errors, true),
                new ModelFactory());
        assertNotNull("model must load, but USE said: " + errors, model);
        api = UseSystemApi.create(model, false);
        system = api.getSystem();
        run("create c : C");
        run("set c.n := 1");
        run("create p : P");
        run("set p.m := 0");
    }

    @Override
    protected void tearDown() {
        Options.explicitVariableDeclarations = oldExplicit;
    }

    /** Runs one command as the shell runs {@code !command}. */
    private void run(String command) throws MSystemException {
        errors.getBuffer().setLength(0);
        MStatement statement = ShellCommandCompiler.compileShellCommand(system.model(), system.state(),
                system.getVariableEnvironment(), command, "<input>", new PrintWriter(errors, true), false);
        assertNotNull("`" + command + "' must compile, but USE said: " + errors, statement);
        if (statement instanceof MEnterOperationStatement || statement instanceof MExitOperationStatement) {
            system.execute(statement, false, true, true);
        } else {
            system.execute(statement);
        }
    }

    /** Runs the shell command {@code step name}. */
    private void step(String name) throws MSystemException {
        system.execute(new MProcessStep(name), true, false, true);
    }

    private String value(String expression) throws Exception {
        return api.evaluate(expression).toString();
    }

    /** The line that the shell command {@code step} prints for the process of the object. */
    private String processLine(String name) {
        for (String line : system.describeProcesses()) {
            if (line.startsWith("Process " + name + " ")) {
                return line;
            }
        }
        return null;
    }

    private interface Command {
        void execute() throws Exception;
    }

    /** The command must fail with a report of USE, not with a run-time exception. Returns the report. */
    private String reportOf(String what, Command command) {
        try {
            command.execute();
        } catch (MSystemException | UseApiException e) {
            return e.getMessage();
        } catch (Exception e) {
            throw new AssertionError("`" + what + "' must fail with a report of USE, but failed with: " + e, e);
        }
        throw new AssertionError("`" + what + "' must fail");
    }

    /** The command must fail with a run-time exception, not with a report of USE. */
    private RuntimeException crashOf(String what, Command command) {
        try {
            command.execute();
        } catch (RuntimeException e) {
            return e;
        } catch (Exception e) {
            throw new AssertionError("`" + what + "' must fail with a run-time exception, but failed with: " + e, e);
        }
        throw new AssertionError("`" + what + "' must fail");
    }

    private void assertReport(String expected, String what, Command command) {
        String report = reportOf(what, command);
        assertTrue("the report of `" + what + "': " + report, report.contains(expected));
    }

    /** The command must fail because the query {@code q(0)} is refused. */
    private void assertRefusedQuery(String what, Command command) {
        assertReport(REFUSED, what, command);
    }

    private void assertStatementRefused(String command) {
        assertRefusedQuery(command, () -> run(command));
    }

    /**
     * The command must fail on the false postcondition of the operation, and the report of
     * the postcondition, which a handler wrote to {@code report}, must name the refused query.
     */
    private void assertPostconditionRefused(String operation, StringWriter report, String command) {
        assertReport("postcondition false in operation call `C::" + operation + "(self:c)'.",
                command, () -> run(command));
        assertTrue("the report of the postcondition: " + report, report.toString().contains(REFUSED));
    }

    private List<String> openCalls() {
        List<String> names = new ArrayList<>();
        for (MOperationCall call : system.getCallStack()) {
            names.add(call.getOperation().name());
        }
        return names;
    }

    /** No call is open, and the names of the shell are still defined. */
    private void assertNoStaleCallOrFrame() throws Exception {
        assertEquals("open calls", List.of(), openCalls());
        assertEquals("P::p", "p", value("p").replace("@", ""));
    }

    /** Runs {@code ?c.loop2(0)} again and again in a thread of its own, and fails at the first stale call. */
    private void assertStackOverflowLeavesNoCall(long stackSize) throws Throwable {
        Throwable[] failure = new Throwable[1];
        Thread thread = new Thread(null, () -> {
            try {
                for (int run = 1; run <= 10; run++) {
                    RuntimeException crash = crashOf("?c.loop2(0)", () -> value("c.loop2(0)"));
                    assertTrue(crash.getMessage(), crash.getMessage().startsWith("Stack overflow."));
                    assertEquals("open calls after run " + run + " with a stack of " + stackSize + " bytes",
                            List.of(), openCalls());
                }
            } catch (Throwable t) {
                failure[0] = t;
            }
        }, "loop2", stackSize);
        thread.start();
        thread.join();
        if (failure[0] != null) {
            throw failure[0];
        }
    }

    /**
     * Whether a call stays behind depends on where the stack overflows, and
     * that moves with the size of the stack and with what the JVM has compiled.
     * A call stays behind most often while the JVM is still cold, so this test
     * comes first and runs on stacks of its own.
     */
    public void testStackOverflowThroughCollectLeavesNoCall() throws Throwable {
        for (long mebibytes : new long[] {4, 2}) {
            assertStackOverflowLeavesNoCall(mebibytes << 20);
        }
        assertEquals("true", value("p.oclIsEnabled()"));
    }

    public void testRefusedQueryWithAParameterLeavesNoCall() throws Exception {
        run("create w : W");
        run("set w.n := 1");

        assertReport("Precondition `positive' of operation call `W::safe(self:w, k:0)' does not hold: (k > 0).",
                "?w.safe(0)", () -> value("w.safe(0)"));

        assertEquals("open calls", List.of(), openCalls());
        assertEquals("true", value("w.oclIsEnabled()"));
        step("w");
        assertEquals("2", value("w.n"));
    }

    private void assertRefusedQueryLeavesNoCall(String expression) throws Exception {
        assertRefusedQuery("?" + expression, () -> value(expression));
        assertNoStaleCallOrFrame();
        assertEquals("true", value("p.oclIsEnabled()"));
    }

    public void testQueryRefusedInAPrecondition() throws Exception {
        assertRefusedQueryLeavesNoCall("c.preThrows(0)");
    }

    public void testQueryRefusedInABody() throws Exception {
        assertRefusedQueryLeavesNoCall("c.bodyThrows()");
    }

    public void testQueryRefusedThreeCallsDeep() throws Exception {
        assertRefusedQueryLeavesNoCall("c.deep3()");
    }

    public void testQueryRefusedInAConstructorPrecondition() throws Exception {
        assertRefusedQueryLeavesNoCall("Pok(9)");
    }

    private void assertFailedStatementIsUndone(String command) throws Exception {
        assertStatementRefused(command);

        assertUndone(command);
    }

    private void assertUndone(String command) throws Exception {
        assertNoStaleCallOrFrame();
        assertEquals("the effects of `" + command + "' are undone", "1", value("c.n"));
        run("set c.n := 8");
        assertEquals("8", value("c.n"));
    }

    public void testFailedSequenceIsUndone() throws Exception {
        assertFailedStatementIsUndone("c.n := 7; c.n := c.q(0)");
    }

    public void testFailedAssignmentLeavesNoCall() throws Exception {
        assertFailedStatementIsUndone("c.n := c.q(0)");
    }

    public void testQueryRefusedInAnOperationBody() throws Exception {
        assertFailedStatementIsUndone("c.soilExpr()");
    }

    public void testQueryRefusedInAnOperationWithAResult() throws Exception {
        assertFailedStatementIsUndone("c.soilRes()");
    }

    public void testQueryRefusedInANestedOperation() throws Exception {
        assertFailedStatementIsUndone("c.outer()");
    }

    public void testQueryRefusedInAnOperationPrecondition() throws Exception {
        assertFailedStatementIsUndone("c.preThrowsOp()");
    }

    public void testQueryRefusedInANestedOperationPrecondition() throws Exception {
        assertFailedStatementIsUndone("c.outerPre()");
    }

    public void testQueryRefusedInAnOperationPostcondition() throws Exception {
        StringWriter report = new StringWriter();
        system.registerPPCHandlerOverride(new SoilPPCHandler(new PrintWriter(report, true)));

        assertPostconditionRefused("postThrowsOp", report, "c.postThrowsOp()");

        assertUndone("c.postThrowsOp()");
    }

    public void testQueryRefusedByOpenterLeavesNoCall() throws Exception {
        assertStatementRefused("openter c legacyPre()");
        assertNoStaleCallOrFrame();
    }

    public void testHandlerOfQueriesRefusesACallWithAFalsePrecondition() throws Exception {
        system.registerPPCHandlerOverride(new ExpressionPPCHandler(new PrintWriter(new StringWriter(), true)));

        assertReport("precondition false in operation call `C::legacyFalse(self:c)'.",
                "openter c legacyFalse()", () -> run("openter c legacyFalse()"));

        assertNoStaleCallOrFrame();
    }

    public void testQueryRefusedByOpexitLeavesNoCall() throws Exception {
        StringWriter report = new StringWriter();
        system.registerPPCHandlerOverride(new OpEnterOpExitPPCHandler(new PrintWriter(report, true)));
        run("openter c legacyPost()");
        assertPostconditionRefused("legacyPost", report, "opexit");
        assertNoStaleCallOrFrame();
    }

    public void testUndoAfterAFailedStatementUndoesTheStatementBeforeIt() throws Exception {
        run("c.n := 4");
        assertStatementRefused("c.soilExpr()");
        assertEquals("4", value("c.n"));

        system.undoLastStatement();

        assertEquals("1", value("c.n"));
    }

    private void start(String className, String name) throws Exception {
        run("create " + name + " : " + className);
        run("set " + name + ".m := 0");
        run("set " + name + ".c := c");
    }

    /** The step of the process fails, changes nothing, and the process p can still step. */
    private void assertFailedStepChangesNothing(String name) throws Exception {
        String at = processLine(name);
        String attributes = value("Tuple{n = c.n, m = " + name + ".m}");

        assertRefusedQuery("step " + name, () -> step(name));

        assertNoStaleCallOrFrame();
        assertEquals(at, processLine(name));
        assertEquals(attributes, value("Tuple{n = c.n, m = " + name + ".m}"));
        step("p");
        assertEquals("1", value("p.m"));
    }

    public void testQueryRefusedInALaterStep() throws Exception {
        start("B", "b");
        step("b");
        assertEquals("Process b at label B.", processLine("b"));

        assertFailedStepChangesNothing("b");
    }

    public void testQueryRefusedInTheFirstStep() throws Exception {
        start("F", "f");
        assertFailedStepChangesNothing("f");
    }

    public void testQueryRefusedInAnAwaitOnArrival() throws Exception {
        start("G", "g");
        run("set c.n := 0");
        assertFailedStepChangesNothing("g");
    }

    public void testQueryRefusedInAnAwaitThatHoldsTheProcess() throws Exception {
        start("G", "g");
        run("set c.n := 2");
        step("g");
        run("set c.n := 0");

        assertFailedStepChangesNothing("g");

        run("set c.n := 1");
        step("g");
        assertEquals("2", value("g.m"));
    }

    public void testQueryRefusedInAProcedureStep() throws Exception {
        start("H", "h");
        step("h");
        step("h");

        assertFailedStepChangesNothing("h");
    }

    public void testQueryRefusedInAResumedCall() throws Exception {
        run("c.waitsBody()");
        run("set c.n := 2");

        assertRefusedQuery("resume 1", () -> system.resumeBlockedCall(1));

        assertNoStaleCallOrFrame();
        assertTrue("the call is discarded", system.getBlockedCalls().isEmpty());
        assertEquals("2", value("c.n"));
        step("p");
    }

    public void testResumedOperationWithoutItsResultLeavesNoCall() throws Exception {
        run("c.noResWaits()");
        run("set c.n := 2");

        try {
            system.resumeBlockedCall(1);
            fail("resume 1 must fail: the operation has no result");
        } catch (MSystemException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith(
                    "Result value of type `Integer' required on exit of operation `C::noResWaits'."));
        }

        assertNoStaleCallOrFrame();
        assertEquals("true", value("p.oclIsEnabled()"));
        step("p");
    }

    // The call that openter opened stays open, and no other call.

    public void testOpenCallSurvivesARefusedQueryAndAFailingCall() throws Exception {
        run("openter c legacyPost()");

        assertRefusedQuery("?c.q(0)", () -> value("c.q(0)"));
        assertEquals(List.of("legacyPost"), openCalls());

        assertStatementRefused("c.soilExpr()");
        assertEquals(List.of("legacyPost"), openCalls());
        assertEquals("1", value("c.n"));
    }
}
