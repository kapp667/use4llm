package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemException;
import org.tzi.use.uml.sys.soil.MProcessStep;
import org.tzi.use.parser.shell.ShellCommandCompiler;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests which bodies the compiler accepts for the PlusCal statements
 * {@code either S1 | S2 end} and {@code with v in S do T end}. What the shell prints
 * for a step that runs them is covered by the shell tests t237 to t241.
 */
public class EitherWithTest extends TestCase {

    private boolean oldExplicit;
    private final StringWriter errors = new StringWriter();

    @Override
    protected void setUp() {
        oldExplicit = Options.explicitVariableDeclarations;
        Options.explicitVariableDeclarations = true;
    }

    @Override
    protected void tearDown() {
        Options.explicitVariableDeclarations = oldExplicit;
    }

    private static String model(String body) {
        return String.join("\n",
                "model Choice",
                "class Pool",
                "attributes",
                "  x : Integer",
                "  free : Set(Integer)",
                "  held : Set(Integer)",
                "end",
                "class Worker",
                "attributes",
                "  p : Pool",
                "operations",
                "  process run()",
                "  begin",
                "    " + body,
                "  end",
                "end",
                "");
    }

    private static String with(String range) {
        return model("label A: with v in " + range + " do self.p.held := self.p.held->including(v) end");
    }

    private MModel load(String source) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(source, "choice.use", new PrintWriter(errors), new ModelFactory());
    }

    public void testWithOverASetCompiles() {
        assertNotNull("USE said: " + errors, load(with("self.p.free - self.p.held")));
    }

    public void testEitherWithTwoBranchesCompiles() {
        assertNotNull("USE said: " + errors, load(model(
                "label A: either await self.p.x > 0; self.p.x := self.p.x - 1 | self.p.x := self.p.x + 2 end")));
    }

    public void testWithOverASequenceIsACompileError() {
        assertNull(load(with("Sequence{1, 2}")));
        assertTrue("USE said: " + errors,
                errors.toString().contains("The range of with must be a Set, found `Sequence(Integer)'."));
    }

    public void testWithOverABagIsACompileError() {
        assertNull(load(with("Bag{1, 2}")));
        assertTrue("USE said: " + errors,
                errors.toString().contains("The range of with must be a Set"));
    }

    public void testWithOverAnIntegerIsACompileError() {
        assertNull(load(with("3")));
        assertTrue("USE said: " + errors,
                errors.toString().contains("The range of with must be a Set"));
    }

    private static final String PICK = String.join("\n",
            "model Pick",
            "class B",
            "attributes",
            "  s : Set(Integer)",
            "  r : Integer",
            "operations",
            "  process run()",
            "  begin",
            "    label A: with v in self.s do self.r := v end",
            "  end",
            "end",
            "");

    private static void run(MSystem system, String command) throws MSystemException {
        system.execute(ShellCommandCompiler.compileShellCommand(system.model(), system.state(),
                system.getVariableEnvironment(), command, "<input>", new PrintWriter(new StringWriter()), false));
    }

    /** The numbers of a with choice name the elements in the order that {@code ?s} prints, not in hash order. */
    public void testWithChoiceNumbersFollowThePrintedOrderOfTheSet() throws Exception {
        String[] inPrintedOrder = {"5", "7", "9"};
        for (int k = 1; k <= 3; k++) {
            MModel model = USECompiler.compileSpecification(PICK, "pick.use", new PrintWriter(errors), new ModelFactory());
            assertNotNull("USE said: " + errors, model);
            MSystem system = new MSystem(model);
            run(system, "new B('b')");
            run(system, "b.s := Set{5, 7, 9}");
            assertEquals("Set{5,7,9}", system.state().objectByName("b").state(system.state())
                    .attributeValue("s").toString().replace(" ", ""));
            if (k == 1) {
                try {
                    system.execute(new MProcessStep("b"), true, false, true);
                    fail("a step with no choice must list its options");
                } catch (MSystemException e) {
                    assertTrue("USE said: " + e.getMessage(), e.getMessage().contains(
                            "1 for 5, 2 for 7, 3 for 9"));
                }
            }
            system.execute(new MProcessStep("b " + k), true, false, true);
            assertEquals("choice " + k, inPrintedOrder[k - 1], system.state().objectByName("b")
                    .state(system.state()).attributeValue("r").toString());
        }
    }
}
