package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests which operation bodies the SOIL statement {@code await cond} is
 * accepted in. A model is loaded from text, so a test sees what a user sees:
 * a model, or no model and an error text. What a loaded {@code await} does at
 * run time is covered by the shell tests t203 to t207.
 */
public class AwaitStatementTest extends TestCase {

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

    private static String body(String statements) {
        return HEAD + "  a()\n  begin\n    " + statements + "\n  end\nend\n";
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
    }

    public void testAwaitAsTopLevelStatementLoads() {
        assertNotNull("USE said: " + errors, load(body("await self.n > 0;\n    self.n := 1")));
        assertNotNull("USE said: " + errors, load(body("label W: await self.n > 0;\n    self.n := 1")));
    }

    public void testAwaitInsideIfLoads() {
        assertNotNull("USE said: " + errors,
                load(body("if self.n = 0 then\n      await self.n > 0\n    end")));
        assertNotNull("USE said: " + errors,
                load(body("if self.n = 0 then\n      self.n := 1\n    else\n      label W: await self.n > 0\n    end")));
    }

    public void testAwaitInsideWhileLoopAndNestedBlockLoads() {
        assertNotNull("USE said: " + errors,
                load(body("while self.n < 3 do\n      await self.n > 0;\n      self.n := self.n + 1\n    end")));
        assertNotNull("USE said: " + errors,
                load(body("begin\n      declare t : Integer;\n      t := 1;\n      begin\n        declare u : Integer;\n"
                        + "        u := t + 1;\n        label W: await self.n > 0;\n        self.n := u\n      end\n    end")));
    }

    public void testAwaitInsideForLoopIsRefused() {
        assertLoadError(body("for i in Set{1, 2} do\n      await self.n > i\n    end"),
                "test:9:6: await is not allowed inside a for loop; use a while loop");
    }

    public void testAwaitInsideForLoopNestedInIfIsRefused() {
        assertLoadError(body("if self.n = 0 then\n      for i in Set{1, 2} do\n        await self.n > i\n      end\n    end"),
                "await is not allowed inside a for loop; use a while loop");
    }

    public void testAwaitConditionMustBeBoolean() {
        assertLoadError(body("await self.n"),
                "test:8:4: Await condition must be of Boolean type, found Integer.");
    }
}
