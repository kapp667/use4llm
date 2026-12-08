package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.ocl.expr.Expression;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Tests the model clause {@code refines atomic} with its {@code map C::a = e} entries:
 * what {@link MModel#refinement()} holds after a compile (claim 7) and the compile
 * errors of the maps and of the refused slice (claims 5 and 6). What the shell prints
 * for a step that breaks the map is covered by the shell tests t231 to t236.
 *
 * {@code MModel.refinement()} is read by name through reflection, so that this class
 * compiles, and the rest of the module's tests run, on a build that does not have it yet.
 */
public class RefinementTest extends TestCase {

    private static final String LOCKED = String.join("\n",
            "model Locked",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "  free : Boolean",
            "end",
            "",
            "class Inc",
            "attributes",
            "  c : Counter",
            "operations",
            "  process run()",
            "  begin",
            "    declare t : Integer;",
            "    label Acq: await self.c.free;",
            "    self.c.free := false;",
            "    label Read: t := self.c.n;",
            "    label Write: self.c.n := t + 1;",
            "    label Rel: self.c.free := true",
            "  end",
            "end",
            "",
            "refines atomic",
            "  map Counter::free = true",
            "");

    private static final String WRONG = String.join("\n",
            "model Wrong",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "  free : Boolean",
            "end",
            "",
            "class Inc",
            "attributes",
            "  c : Counter",
            "operations",
            "  process run()",
            "  begin",
            "    declare t : Integer;",
            "    label Acq: await self.c.free;",
            "    self.c.free := false;",
            "    label Read: t := self.c.n;",
            "    label Write: self.c.n := t + 1;",
            "    label Rel: self.c.free := true",
            "  end",
            "end",
            "",
            "refines atomic",
            "");

    private static final String PLAIN = String.join("\n",
            "model Plain",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "  free : Boolean",
            "end",
            "",
            "class Inc",
            "attributes",
            "  c : Counter",
            "operations",
            "  process run()",
            "  begin",
            "    declare t : Integer;",
            "    label Acq: await self.c.free;",
            "    self.c.free := false;",
            "    label Read: t := self.c.n;",
            "    label Write: self.c.n := t + 1;",
            "    label Rel: self.c.free := true",
            "  end",
            "end",
            "");

    private static final String BAD = String.join("\n",
            "model Bad",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "end",
            "",
            "class Inc",
            "attributes",
            "  c : Counter",
            "operations",
            "  process run()",
            "  begin",
            "    label A: self.c.n := self.c.n + 1",
            "  end",
            "end",
            "",
            "refines atomic",
            "  map Counter::m = 0",
            "  map Nope::n = 0",
            "  map Counter::n = true",
            "  map Counter::n = 0",
            "  map Counter::n = 1",
            "");

    private static final String NOPROC = String.join("\n",
            "model NoProc",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "end",
            "",
            "association Own between",
            "  Counter [0..1] role owner",
            "  Counter [*] role owned",
            "end",
            "",
            "refines Other",
            "");

    private static final String NOPROC2 = String.join("\n",
            "model NoProc2",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "end",
            "",
            "association Own between",
            "  Counter [0..1] role owner",
            "  Counter [*] role owned",
            "end",
            "",
            "refines atomic",
            "refines atomic",
            "");

    private static final String PREPOST = String.join("\n",
            "model PrePost",
            "",
            "class Counter",
            "attributes",
            "  n : Integer",
            "end",
            "",
            "class Inc",
            "attributes",
            "  c : Counter",
            "operations",
            "  process run()",
            "  begin",
            "    label A: self.c.n := self.c.n + 1",
            "  end",
            "  post up: self.c.n > 0",
            "end",
            "",
            "refines atomic",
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

    private MModel compile(String source, String file) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(source, file, new PrintWriter(errors), new ModelFactory());
    }

    private List<String> errorLines() {
        return Arrays.asList(errors.toString().split("\\R"));
    }

    private static Object refinement(MModel model) throws Exception {
        return MModel.class.getMethod("refinement").invoke(model);
    }

    private void assertRefused(String source, String file, String... expected) {
        assertNull("the model must not load", compile(source, file));
        List<String> lines = errorLines();
        for (String line : expected) {
            assertTrue("missing line: " + line + "\nUSE said: " + errors, lines.contains(line));
        }
    }

    // claim 7

    public void testRightMapIsKept() throws Exception {
        MModel model = compile(LOCKED, "locked.use");
        assertNotNull("USE said: " + errors, model);
        Map<?, ?> map = (Map<?, ?>) refinement(model);
        assertNotNull("refinement() of a model with refines atomic", map);
        assertEquals(1, map.size());
        MAttribute attribute = (MAttribute) map.keySet().iterator().next();
        assertEquals("free", attribute.name());
        assertEquals("Counter", attribute.owner().name());
        Expression expression = (Expression) map.values().iterator().next();
        assertTrue("the map of free is Boolean", expression.type().isTypeOfBoolean());
    }

    public void testNoRefinesGivesNull() throws Exception {
        MModel model = compile(PLAIN, "plain.use");
        assertNotNull("USE said: " + errors, model);
        assertNull(refinement(model));
    }

    public void testRefinesWithoutMapGivesEmptyMap() throws Exception {
        MModel model = compile(WRONG, "wrong.use");
        assertNotNull("USE said: " + errors, model);
        Map<?, ?> map = (Map<?, ?>) refinement(model);
        assertNotNull("refinement() of a model with refines atomic and no map", map);
        assertTrue(map.isEmpty());
    }

    // claim 5

    public void testMapErrors() {
        assertRefused(BAD, "bad.use",
                "bad.use:19:15: `refines atomic' maps `Counter::m', which is not an attribute of `Counter'.",
                "bad.use:20:6: `refines atomic' maps an attribute of `Nope', which is not a class.",
                "bad.use:21:15: The map of `Counter::n' has type `Boolean', which does not conform to the attribute's type `Integer'.",
                "bad.use:23:15: `refines atomic' maps `Counter::n' more than once.");
    }

    // claim 6

    public void testOnlyAtomicIsSupported() {
        assertRefused(NOPROC, "noproc.use",
                "noproc.use:13:8: `refines Other': only `refines atomic', the atomic reading of this model, is supported.");
    }

    public void testRefinesTwiceNeedsProcessAndRefusesAssociations() {
        assertRefused(NOPROC2, "noproc2.use",
                "noproc2.use:14:8: The model declares `refines' more than once.",
                "noproc2.use:13:8: `refines atomic' needs a process operation; the model has none.",
                "noproc2.use:13:8: `refines atomic' does not map links; the model has associations.");
    }

    public void testPreAndPostconditionsAreRefused() {
        assertRefused(PREPOST, "prepost.use",
                "prepost.use:19:8: `refines atomic' does not read pre- or postconditions; process operation `Inc::run' has one.");
    }
}
