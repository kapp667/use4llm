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
 * Tests the SOIL statement {@code label L: stmt}. A label marks a point where
 * a later translator stage may split an operation. In USE it changes nothing:
 * the body runs as one call and ends in the same state as without labels.
 * Models are loaded from text, so a test sees what a user sees on load:
 * a model, or no model and an error text.
 */
public class LabelledStatementTest extends TestCase {

    private static final String HEAD =
            "model M\n" +
            "class Register\n" +
            "attributes\n" +
            "  n : Integer\n" +
            "operations\n";

    private static final String INC_BY_HEAD =
            "  incBy(k : Integer)\n" +
            "  begin\n" +
            "    declare i : Integer, t : Integer;\n";

    /** The body of incBy with a placeholder for each of the five labels. */
    private static String incByBody(String init, String loop, String write, String big, String small) {
        return INC_BY_HEAD +
                "    " + init + "i := 0;\n" +
                "    " + loop + "while i < k do\n" +
                "      t := self.n;\n" +
                "      " + write + "self.n := t + 1;\n" +
                "      i := i + 1\n" +
                "    end;\n" +
                "    if k > 2 then\n" +
                "      " + big + "self.n := self.n + 100\n" +
                "    else\n" +
                "      " + small + "self.n := self.n\n" +
                "    end\n" +
                "  end\n";
    }

    private static final String PLAIN = HEAD + incByBody("", "", "", "", "") + "end\n";

    private static final String LABELLED = HEAD + incByBody(
            "label init:\n    ", "label loop:\n    ", "label write:\n      ",
            "label big:\n        ", "label small:\n        ") + "end\n";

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

    private MModel load(String text) {
        errors.getBuffer().setLength(0);
        return USECompiler.compileSpecification(text, "test", new PrintWriter(errors), new ModelFactory());
    }

    private MModel loadOk(String text) {
        MModel model = load(text);
        assertNotNull("model must load, but USE said: " + errors, model);
        return model;
    }

    /** A model with one operation `op` in class Register holding the given statements. */
    private static String withBody(String statements) {
        return HEAD +
                "  op()\n" +
                "  begin\n" +
                "    " + statements + "\n" +
                "  end\n" +
                "end\n";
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
        // the usual USE prefix: name:line:col:
        assertTrue("error must carry a file:line:col: prefix: " + out,
                java.util.regex.Pattern.compile("test:\\d+:\\d+: ").matcher(out).find());
    }

    private String runIncBy(String modelText, int k) throws Exception {
        UseSystemApi api = UseSystemApi.create(loadOk(modelText), false);
        api.createObject("Register", "r");
        api.setAttributeValue("r", "n", "0");
        MSystem system = api.getSystem();
        MStatement call = SoilCompiler.compileStatement(system.model(), system.state(),
                system.getVariableEnvironment(), "r.incBy(" + k + ")", "<input>", NullPrintWriter.getInstance(), false);
        assertNotNull("r.incBy(" + k + ") must compile", call);
        assertTrue("r.incBy(" + k + ") must run", system.execute(call).wasSuccessfull());
        return api.evaluate("r.n").toString();
    }

    private String printed(MModel model) {
        StringWriter out = new StringWriter();
        PrintWriter pw = new PrintWriter(out);
        model.processWithVisitor(new MMPrintVisitor(pw));
        pw.flush();
        return out.toString().replace("\r\n", "\n");
    }

    // C1, C2: a labelled body ends in the state of the unlabelled body
    public void testLabelledOperationEndsInTheStateOfThePlainOne() throws Exception {
        assertEquals("103", runIncBy(PLAIN, 3));
        assertEquals("103", runIncBy(LABELLED, 3));
        assertEquals("1", runIncBy(LABELLED, 1));
    }

    // C2: a label only in the else branch of the if
    public void testLabelInTheElseBranchOnly() throws Exception {
        String onlySmall = HEAD + incByBody("", "", "", "", "label small:\n        ") + "end\n";
        assertEquals("1", runIncBy(onlySmall, 1));
    }

    // C4
    public void testSecondLabelOnTheSameStatementIsRefused() {
        assertLoadError(withBody("label a: label b: self.n := 1"), "`b'", "cannot carry a second label");
    }

    public void testLabelInsideTheBodyOfALabelledWhileIsAccepted() {
        // a label inside the body of a labelled while is not a second label on one statement
        loadOk(withBody("label a: while self.n < 3 do label b: self.n := self.n + 1 end"));
    }

    // C5
    public void testLabelWithoutStatementAtTheEndOfTheBodyIsRefused() {
        assertLoadError(withBody("self.n := 1; label a:"), "`a'", "is not followed by a statement");
    }

    public void testLabelBeforeAnEmptyStatementIsRefused() {
        assertLoadError(withBody("label a: ;"), "`a'", "is not followed by a statement");
    }

    public void testLabelBeforeAStatementIsAccepted() {
        loadOk(withBody("label a: self.n := 1"));
    }

    // C6
    public void testSameNameTwiceInASequenceIsRefused() {
        assertLoadError(withBody("label write: self.n := 1; label write: self.n := 2"),
                "`write'", "is used twice");
    }

    public void testSameNameInsideAndOutsideAWhileIsRefused() {
        assertLoadError(withBody(
                "label write: self.n := 1; while self.n < 3 do label write: self.n := self.n + 1 end"),
                "`write'", "is used twice");
    }

    public void testSameNameInBothBranchesOfAnIfIsRefused() {
        assertLoadError(withBody(
                "if self.n > 0 then label write: self.n := 1 else label write: self.n := 2 end"),
                "`write'", "is used twice");
    }

    public void testSameNameInTwoOperationsAndTwoClassesLoads() {
        loadOk("model M\n" +
                "class A\n" +
                "attributes\n  n : Integer\n" +
                "operations\n" +
                "  p() begin label write: self.n := 1 end\n" +
                "  q() begin label write: self.n := 2 end\n" +
                "end\n" +
                "class B\n" +
                "attributes\n  n : Integer\n" +
                "operations\n" +
                "  p() begin label write: self.n := 3 end\n" +
                "end\n");
    }

    // C7: `label` stays an identifier
    public void testLabelStaysAnIdentifierInAModel() {
        loadOk("model M\n" +
                "class Tag\n" +
                "attributes\n  label : String\n" +
                "operations\n" +
                "  label() : String\n" +
                "  begin\n" +
                "    declare label : String;\n" +
                "    label := 'x';\n" +
                "    self.label := label;\n" +
                "    result := label\n" +
                "  end\n" +
                "end\n");
    }

    // C8: the printed body, exact layout
    private static final String PRINTED_BODY =
            "    begin\n" +
            "      declare i : Integer, t : Integer;\n" +
            "      label init:\n" +
            "      i := 0;\n" +
            "      label loop:\n" +
            "      while (i < k) do\n" +
            "        t := self.n;\n" +
            "        label write:\n" +
            "        self.n := (t + 1);\n" +
            "        i := (i + 1);\n" +
            "      end;\n" +
            "      if (k > 2) then\n" +
            "        label big:\n" +
            "        self.n := (self.n + 100)\n" +
            "      else\n" +
            "        label small:\n" +
            "        self.n := self.n\n" +
            "      end;\n" +
            "    end\n";

    /** Spaces at the end of a line carry no meaning, so they are cut before the comparison. */
    private static String trimLineEnds(String s) {
        return s.replaceAll("[ \t]+\n", "\n");
    }

    public void testPrintedPlainBodyHasTheLayoutOfTheLabelledBodyWithoutLabelLines() {
        // control: the printer already gives this layout for a body without labels
        String expected = PRINTED_BODY.replaceAll("      +label [a-z]+:\n", "");
        String actual = trimLineEnds(printed(loadOk(PLAIN)));
        assertTrue("printed model must contain:\n" + expected + "\nbut was:\n" + actual,
                actual.contains(expected));
    }

    public void testPrintedLabelledBodyHasEachLabelOnItsOwnLineAtTheIndentOfItsStatement() {
        String actual = trimLineEnds(printed(loadOk(LABELLED)));
        assertTrue("printed model must contain:\n" + PRINTED_BODY + "\nbut was:\n" + actual,
                actual.contains(PRINTED_BODY));
    }

    public void testPrintedLabelledModelIsAFixedPointAndRunsLikeTheOriginal() throws Exception {
        String once = printed(loadOk(LABELLED));
        MModel reloaded = load(once);
        assertNotNull("the printed model must load, but USE said: " + errors, reloaded);
        assertEquals(once, printed(reloaded));
        assertEquals("103", runIncBy(once, 3));
    }
}
