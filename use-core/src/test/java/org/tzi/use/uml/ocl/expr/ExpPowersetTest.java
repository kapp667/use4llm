package org.tzi.use.uml.ocl.expr;

import junit.framework.TestCase;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.config.Options;
import org.tzi.use.parser.ocl.OCLCompiler;
import org.tzi.use.parser.soil.SoilCompiler;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemException;
import org.tzi.use.uml.sys.soil.MStatement;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests the OCL operation {@code Set(T)->powerset() : Set(Set(T))}, TLA+'s SUBSET.
 * Expressions are compiled and evaluated from text exactly as the shell does for
 * {@code ?expr}, so a test sees what a user sees: the printed value with its type,
 * a compile error, or an explicit evaluation error. The numbers C1 to C25 are the
 * claims of the specification. C21 and C22 are controls: the name {@code powerset}
 * is already free in a model and must stay usable as an attribute and an operation.
 */
public class ExpPowersetTest extends TestCase {

    private static final String MODEL =
            "model PowersetDemo\n" +
            "class Item\n" +
            "attributes\n" +
            "  powerset : Integer\n" +
            "operations\n" +
            "  powerset() : Integer = 7\n" +
            "end\n";

    private final StringWriter errors = new StringWriter();
    private MSystem system;
    private UseSystemApi api;

    @Override
    protected void setUp() throws Exception {
        MModel model = USECompiler.compileSpecification(MODEL, "test", new PrintWriter(errors), new ModelFactory());
        assertNotNull("model must load, but USE said: " + errors, model);
        api = UseSystemApi.create(model, false);
        system = api.getSystem();
    }

    /** What `?expr` prints, or the compile error text; an evaluation error fails the test. */
    private String shell(String expr) {
        errors.getBuffer().setLength(0);
        Expression compiled = OCLCompiler.compileExpression(system.model(), system.state(), expr,
                "<input>", new PrintWriter(errors, true), system.varBindings());
        if (compiled == null) {
            return errors.toString().replace("\r\n", "\n").trim();
        }
        Value v = new Evaluator().eval(compiled, system.state(), system.varBindings());
        return "-> " + v.toStringWithType();
    }

    /** Compiles `expr` (which must compile) and returns the message of the evaluation error it raises. */
    private String evalError(String expr) {
        errors.getBuffer().setLength(0);
        Expression compiled = OCLCompiler.compileExpression(system.model(), system.state(), expr,
                "<input>", new PrintWriter(errors, true), system.varBindings());
        assertNotNull("`" + expr + "' must compile, but USE said: " + errors, compiled);
        try {
            Value v = new Evaluator().eval(compiled, system.state(), system.varBindings());
            fail("`" + expr + "' must raise an evaluation error, but gave " + v.toStringWithType());
        } catch (MultiplicityViolationException e) {
            return e.getMessage();
        }
        return null;
    }

    private void createItems() throws Exception {
        // as `!create i1 : Item` does in the shell: an object named i1, reachable as the variable i1
        api.createObject("Item", "i1");
        api.createObject("Item", "i2");
    }

    private org.tzi.use.uml.sys.StatementEvaluationResult run(String input) throws Exception {
        errors.getBuffer().setLength(0);
        MStatement statement = SoilCompiler.compileStatement(system.model(), system.state(),
                system.getVariableEnvironment(), input, "<input>", new PrintWriter(errors, true), false);
        assertNotNull("`" + input + "' must compile, but USE said: " + errors, statement);
        return system.execute(statement);
    }

    // C1
    public void testEmptySetHasOnlyTheEmptySubset() {
        assertEquals("-> Set{Set{}} : Set(Set(OclVoid))", shell("Set{}->powerset()"));
    }

    // C2
    public void testSingleton() {
        assertEquals("-> Set{Set{},Set{1}} : Set(Set(Integer))", shell("Set{1}->powerset()"));
    }

    // C3
    public void testTwoElements() {
        assertEquals("-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))", shell("Set{1,2}->powerset()"));
    }

    // C4
    public void testThreeElementsInAnyWrittenOrder() {
        assertEquals("-> Set{Set{},Set{1},Set{2},Set{3},Set{1,2},Set{1,3},Set{2,3},Set{1,2,3}} : Set(Set(Integer))",
                shell("Set{3,1,2}->powerset()"));
    }

    // C5
    public void testSizeIsTwoToTheN() {
        assertEquals("-> 8 : Integer", shell("Set{1,2,3}->powerset()->size()"));
        for (int n = 0; n <= 10; n++) {
            assertEquals("n = " + n, "-> " + (1 << n) + " : Integer",
                    shell((n == 0 ? "Set{}" : "Set{1.." + n + "}") + "->powerset()->size()"));
        }
    }

    // C6
    public void testIncludes() {
        assertEquals("-> true : Boolean", shell("Set{1,2}->powerset()->includes(Set{1})"));
        assertEquals("-> false : Boolean", shell("Set{1,2}->powerset()->includes(Set{3})"));
    }

    // C7
    public void testExists() {
        assertEquals("-> true : Boolean", shell("Set{1,2}->powerset()->exists(s | s->size() = 2)"));
    }

    // C8
    public void testForAll() {
        assertEquals("-> false : Boolean", shell("Set{1,2}->powerset()->forAll(s | s->includesAll(Set{1}))"));
    }

    // C9
    public void testSelect() {
        assertEquals("-> Set{Set{1,2},Set{1,3},Set{2,3}} : Set(Set(Integer))",
                shell("Set{1,2,3}->powerset()->select(s | s->size() = 2)"));
    }

    // C10
    public void testCollect() {
        assertEquals("-> Bag{0,1,1,2} : Bag(Integer)", shell("Set{1,2}->powerset()->collect(s | s->size())"));
    }

    // C11
    public void testStrings() {
        assertEquals("-> Set{Set{},Set{'a'},Set{'b'},Set{'a','b'}} : Set(Set(String))",
                shell("Set{'a','b'}->powerset()"));
    }

    // C12
    public void testSetOfSets() {
        assertEquals("-> Set{Set{},Set{Set{1}},Set{Set{2}},Set{Set{1},Set{2}}} : Set(Set(Set(Integer)))",
                shell("Set{Set{1},Set{2}}->powerset()"));
    }

    // C13
    public void testUndefinedElementIsAnOrdinaryElement() {
        assertEquals("-> Set{Set{},Set{null},Set{1},Set{null,1}} : Set(Set(Integer))",
                shell("Set{1,oclUndefined(Integer)}->powerset()"));
    }

    // C14
    public void testUndefinedReceiverGivesUndefined() {
        assertEquals("-> null : OclVoid", shell("oclUndefined(Set(Integer))->powerset()"));
    }

    // C15
    public void testBagIsRefused() {
        String out = shell("Bag{1,2}->powerset()");
        assertTrue(out, out.startsWith("<input>:1:"));
        assertTrue(out, out.contains("Undefined operation `Bag(Integer)->powerset()'."));
        // control: the Bag itself and its conversion to a set are fine
        assertEquals("-> Bag{1,2} : Bag(Integer)", shell("Bag{1,2}"));
    }

    // C16
    public void testSequenceIsRefused() {
        String out = shell("Sequence{1,2}->powerset()");
        assertTrue(out, out.startsWith("<input>:1:"));
        assertTrue(out, out.contains("Undefined operation `Sequence(Integer)->powerset()'."));
    }

    // C17
    public void testOrderedSetIsRefused() {
        String out = shell("OrderedSet{1,2}->powerset()");
        assertTrue(out, out.startsWith("<input>:1:"));
        assertTrue(out, out.contains("Undefined operation `OrderedSet(Integer)->powerset()'."));
    }

    // C18
    public void testBagThroughAsSetWorks() {
        assertEquals("-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))",
                shell("Bag{1,1,2}->asSet()->powerset()"));
    }

    // C19
    public void testExtraArgumentIsRefused() {
        String out = shell("Set{1}->powerset(Set{2})");
        assertTrue(out, out.startsWith("<input>:1:"));
        assertTrue(out, out.contains("Undefined operation `Set(Integer)->powerset(Set(Integer))'."));
    }

    // C20
    public void testObjects() throws Exception {
        createItems();
        assertEquals("-> Set{Set{},Set{i1},Set{i2},Set{i1,i2}} : Set(Set(Item))",
                shell("Set{i1,i2}->powerset()"));
        assertEquals("-> true : Boolean",
                shell("Item.allInstances()->powerset()->exists(s | s->size() = 2 and s->forAll(x | x.powerset() = 7))"));
    }

    // C21 (control: passes today)
    public void testAttributeAndOperationNamedPowersetKeepWorking() throws Exception {
        createItems();
        assertTrue(run("i1.powerset := 3").wasSuccessfull());
        assertEquals("-> 3 : Integer", shell("i1.powerset"));
        assertEquals("-> 7 : Integer", shell("i1.powerset()"));
    }

    // C22 (control: passes today)
    public void testOperationNamedPowersetInsideCollect() throws Exception {
        createItems();
        assertEquals("-> Bag{7,7} : Bag(Integer)", shell("Set{i1,i2}->collect(x | x.powerset())"));
    }

    // C23
    public void testLimitSizeIsStillAnswered() {
        assertEquals("-> 65536 : Integer", shell("Set{1..16}->powerset()->size()"));
    }

    // C24
    public void testOverTheLimitIsAnExplicitError() {
        assertEquals("powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.",
                evalError("Set{1..17}->powerset()->size()"));
    }

    // C25
    public void testOverTheLimitInAStatementFailsAndLeavesTheAttributeUndefined() throws Exception {
        createItems();
        String message = null;
        try {
            run("i1.powerset := Set{1..17}->powerset()->size()");
            fail("the statement must fail");
        } catch (MSystemException e) {
            message = e.getMessage().replace("\r\n", "\n");
        }
        assertTrue(message, message.contains("failed due to following reason:\n"
                + "  powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements."));
        assertEquals("-> null : OclVoid", shell("i1.powerset"));
    }

    // Hidden-check material of the specification: every element of the result is a subset of the receiver.
    public void testEveryElementIsASubsetOfTheReceiver() {
        assertEquals("-> true : Boolean",
                shell("let s = Set{2,4,6,8,10} in s->powerset()->forAll(t | s->includesAll(t))"));
        assertEquals("-> 32 : Integer", shell("Set{2,4,6,8,10}->powerset()->size()"));
    }
}
