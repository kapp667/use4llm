package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;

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
}
