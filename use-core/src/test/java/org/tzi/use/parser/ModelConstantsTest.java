package org.tzi.use.parser;

import junit.framework.TestCase;
import org.tzi.use.api.UseSystemApi;
import org.tzi.use.config.Options;
import org.tzi.use.parser.ocl.OCLCompiler;
import org.tzi.use.parser.soil.SoilCompiler;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MMPrintVisitor;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.VarBindings;
import org.tzi.use.uml.sys.soil.MStatement;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Locale;

/**
 * Tests the model constants and assumptions of a USE model, the equivalent of TLA+'s
 * {@code CONSTANT} and {@code ASSUME}: a block {@code constants} with typed names and
 * {@code assume Name: expr} definitions. Models, expressions and statements are compiled
 * from text, so a test sees what a user sees. The values are given by a shell command, and
 * the shell output is pinned by the ShellIT pairs t190 to t198. The numbers C1 to C12 are the
 * claims of the specification.
 */
public class ModelConstantsTest extends TestCase {

    /** The model of the specification: constants read by an invariant, a pre, a post, a body, a query and a derived operation. */
    private static final String BANK =
            "model Bank\n" +
            "\n" +
            "constants\n" +
            "  N : Integer\n" +
            "  Names : Set(String);\n" +
            "  Debug : Boolean\n" +
            "\n" +
            "assume Positive: N > 0\n" +
            "assume Enough: Names->size() <= N\n" +
            "\n" +
            "class Account\n" +
            "attributes\n" +
            "  balance : Integer\n" +
            "operations\n" +
            "  deposit(x : Integer)\n" +
            "    begin\n" +
            "      self.balance := self.balance + x;\n" +
            "      if self.balance > N then self.balance := N end\n" +
            "    end\n" +
            "    pre small: x <= N\n" +
            "    post capped: self.balance <= N\n" +
            "  limit() : Integer = N * 2\n" +
            "  shadow(N : Integer) : Integer = N\n" +
            "end\n" +
            "\n" +
            "constraints\n" +
            "context Account inv underCap: balance <= N\n";

    /** A model without constants, for the controls. */
    private static final String PLAIN =
            "model Plain\n" +
            "enum Color { red, green }\n" +
            "class C\n" +
            "attributes\n" +
            "  n : Integer\n" +
            "operations\n" +
            "  twice() : Integer = n * 2\n" +
            "end\n" +
            "constraints\n" +
            "context C inv small: n < 100\n";

    /** The names `constants` and `assume` as ordinary names. */
    private static final String KW =
            "model K\n" +
            "class K\n" +
            "attributes\n" +
            "  assume : Integer\n" +
            "  constants : Integer\n" +
            "operations\n" +
            "  inc() : Integer = assume + constants\n" +
            "end\n" +
            "class constants end\n" +
            "association assume between\n" +
            "  K [*] role k\n" +
            "  constants [*] role c\n" +
            "end\n";

    private boolean oldExplicit;
    private Locale oldLocale;

    @Override
    protected void setUp() {
        oldExplicit = Options.explicitVariableDeclarations;
        Options.explicitVariableDeclarations = true;
        oldLocale = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @Override
    protected void tearDown() {
        Options.explicitVariableDeclarations = oldExplicit;
        Locale.setDefault(oldLocale);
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

    /** The model must be refused, and the message must say why. The message is normalised to one line ending. */
    private void assertRefused(String text, String... fragments) {
        MModel model = load(text);
        String said = errors.toString().replace("\r\n", "\n");
        assertNull("the model must be refused, but it loaded", model);
        assertFalse("USE must say why", said.isBlank());
        for (String fragment : fragments) {
            assertTrue("USE must say `" + fragment + "', but said: " + said, said.contains(fragment));
        }
    }

    private Expression compileOk(MModel model, String text) {
        errors.getBuffer().setLength(0);
        Expression expr = OCLCompiler.compileExpression(model, text, "<input>", new PrintWriter(errors), new VarBindings());
        assertNotNull("`" + text + "' must compile, but USE said: " + errors, expr);
        return expr;
    }

    private String errorOf(MModel model, String text) {
        errors.getBuffer().setLength(0);
        Expression expr = OCLCompiler.compileExpression(model, text, "<input>", new PrintWriter(errors), new VarBindings());
        assertNull("`" + text + "' must be refused", expr);
        return errors.toString().replace("\r\n", "\n");
    }

    private String printed(MModel model) {
        StringWriter out = new StringWriter();
        PrintWriter pw = new PrintWriter(out);
        model.processWithVisitor(new MMPrintVisitor(pw));
        pw.flush();
        return out.toString().replace("\r\n", "\n");
    }

    // C1: a constant is read by its bare name in every place an expression may stand
    public void testModelWithConstantsInEveryKindOfExpressionLoads() {
        MModel model = loadOk(BANK);
        assertNotNull(model.getClass("Account"));
    }

    // C1: the constant has the declared type
    public void testConstantsReadAsTheirDeclaredTypes() {
        MModel model = loadOk(BANK);
        assertEquals("Integer", compileOk(model, "N + 1").type().toString());
        assertEquals("Set(String)", compileOk(model, "Names").type().toString());
        assertEquals("Boolean", compileOk(model, "Debug").type().toString());
        assertEquals("Integer", compileOk(model, "Names->size() + N").type().toString());
    }

    // C1: the declared type is enforced: a constant is not an untyped name
    public void testConstantIsTypeChecked() {
        MModel model = loadOk(BANK);
        errorOf(model, "N and true");
        errorOf(model, "Names + 1");
        errorOf(model, "Debug + 1");
    }

    // C1 control: an unknown name is still refused, and says which name
    public void testUnknownNameIsStillUndefined() {
        MModel model = loadOk(PLAIN);
        String said = errorOf(model, "M + 1");
        assertTrue(said, said.contains("M"));
    }

    // C1: the allowed types are Integer, Boolean, String and a Set of one of them
    public void testAllowedConstantTypesLoad() {
        MModel model = loadOk(
                "model T\n" +
                "constants\n" +
                "  I : Integer\n" +
                "  B : Boolean\n" +
                "  S : String\n" +
                "  SI : Set(Integer)\n" +
                "  SB : Set(Boolean)\n" +
                "  SS : Set(String)\n" +
                "class C end\n");
        assertEquals("Set(Integer)", compileOk(model, "SI").type().toString());
        assertEquals("Set(Boolean)", compileOk(model, "SB").type().toString());
        assertEquals("String", compileOk(model, "S").type().toString());
    }

    // C1: the blocks may stand anywhere among the top-level definitions, any number of each
    public void testBlocksStandAnywhereAndRepeat() {
        MModel model = loadOk(
                "model T\n" +
                "class A end\n" +
                "constants\n" +
                "  N : Integer\n" +
                "assume P1: N > 0\n" +
                "class B end\n" +
                "constants\n" +
                "  M : Integer\n" +
                "assume P2: N < M\n" +
                "assume P3: M > 0\n" +
                "association AB between\n" +
                "  A [*] role a\n" +
                "  B [*] role b\n" +
                "end\n");
        assertEquals("Integer", compileOk(model, "N + M").type().toString());
    }

    // C2: a variable shadows a constant
    public void testVariablesShadowConstants() {
        MModel model = loadOk(BANK);
        assertEquals("String", compileOk(model, "let N = 'x' in N").type().toString());
        assertEquals("Integer", compileOk(model, "let N = 'x' in N.size()").type().toString());
        assertEquals("Bag(String)", compileOk(model, "Set{'a'}->collect(N | N)").type().toString());
    }

    // C2: the parameter of an operation shadows the constant in the body
    public void testParameterShadowsConstantInBody() {
        loadOk(
                "model T\n" +
                "constants\n" +
                "  N : Integer\n" +
                "class C\n" +
                "operations\n" +
                "  shadow(N : String) : Integer = N.size()\n" +
                "  plain() : Integer = N + 1\n" +
                "end\n");
    }

    // C4: an assumption that is not Boolean is refused at load
    public void testAssumptionMustBeBoolean() {
        loadOk("model X\nconstants\n  N : Integer\nassume Good: N > 0\nclass C end\n");
        assertRefused("model X\nconstants\n  N : Integer\nassume Bad: N + 1\nclass C end\n",
                "Assumption `Bad' has type `Integer'. An assumption must be of type Boolean.");
    }

    // C4: an assumption reads constants only: other names are refused
    public void testAssumptionWithUnknownNameIsRefused() {
        loadOk("model X\nconstants\n  N : Integer\nassume Good: N > 0\nclass C end\n");
        MModel refused = load("model X\nconstants\n  N : Integer\nassume Bad: Q > 0\nclass C end\n");
        assertNull("an assumption over an unknown name must be refused", refused);
        assertTrue(errors.toString(), errors.toString().contains("Q"));
    }

    // C8: a constant of another type is refused
    public void testConstantOfTypeRealIsRefused() {
        assertRefused("model X\nconstants\n  R : Real\nclass C end\n",
                "Constant `R' has type `Real'. A constant has type Integer, Boolean, String, or a Set of one of them.");
    }

    // C8: so is a collection of anything but the three basic types, and a class
    public void testOtherConstantTypesAreRefused() {
        loadOk("model X\nconstants\n  S : Set(Integer)\nclass C end\n");
        assertRefused("model X\nconstants\n  S : Set(Real)\nclass C end\n", "Constant `S'", "has type");
        assertRefused("model X\nconstants\n  S : Set(Set(Integer))\nclass C end\n", "Constant `S'", "has type");
        assertRefused("model X\nconstants\n  S : Sequence(Integer)\nclass C end\n", "Constant `S'", "has type");
        assertRefused("model X\nconstants\n  S : Bag(Integer)\nclass C end\n", "Constant `S'", "has type");
        assertRefused("model X\nclass C end\nconstants\n  S : C\n");
    }

    // C8: a name is declared once
    public void testDuplicateConstantIsRefused() {
        assertRefused("model X\nconstants\n  N : Integer\n  N : Integer\nclass C end\n",
                "Constant `N' is already declared.");
        assertRefused("model X\nconstants\n  N : Integer\nconstants\n  N : Boolean\nclass C end\n",
                "Constant `N' is already declared.");
    }

    // C8: a constant must not have the name of an attribute or a role
    public void testConstantNamedLikeAnAttributeIsRefused() {
        assertRefused("model X\nconstants\n  balance : Integer\nclass C\nattributes\n  balance : Integer\nend\n",
                "Constant `balance' has the name of an attribute or role of class `C'.");
    }

    public void testConstantNamedLikeARoleIsRefused() {
        assertRefused(
                "model X\nconstants\n  peer : Integer\n" +
                "class C end\nclass D end\n" +
                "association CD between\n  C [*] role peer\n  D [*] role other\nend\n",
                "Constant `peer' has the name of an attribute or role of class");
    }

    // C8: an assumption name is declared once
    public void testDuplicateAssumptionIsRefused() {
        assertRefused(
                "model X\nconstants\n  N : Integer\nassume X: N > 0\nassume X: N > 1\nclass C end\n",
                "Assumption `X' is already declared.");
    }

    // C9: a constant cannot be assigned in an operation body
    public void testConstantCannotBeAssignedInAnOperationBody() {
        loadOk(
                "model X\nconstants\n  N : Integer\n" +
                "class C\nattributes\n  n : Integer\noperations\n" +
                "  set()\n  begin\n    self.n := N\n  end\nend\n");
        MModel refused = load(
                "model X\nconstants\n  N : Integer\n" +
                "class C\nattributes\n  n : Integer\noperations\n" +
                "  set()\n  begin\n    N := 8\n  end\nend\n");
        assertNull("`N := 8' must be refused in a body", refused);
        String said = errors.toString();
        assertTrue(said, said.contains("N"));
        assertTrue(said, said.toLowerCase(Locale.ROOT).contains("constant"));
    }

    // C9: a constant cannot be assigned in the shell
    public void testConstantCannotBeAssignedInTheShell() throws Exception {
        UseSystemApi api = UseSystemApi.create(loadOk(BANK), false);
        errors.getBuffer().setLength(0);
        MStatement statement = SoilCompiler.compileStatement(api.getSystem().model(), api.getSystem().state(),
                api.getSystem().getVariableEnvironment(), "N := 8", "<input>", new PrintWriter(errors, true), false);
        assertNull("`N := 8' must be refused", statement);
        String said = errors.toString();
        assertTrue(said, said.contains("N"));
        assertTrue(said, said.toLowerCase(Locale.ROOT).contains("constant"));
    }

    // C9 control: an ordinary variable can still be assigned
    public void testVariableCanStillBeAssigned() throws Exception {
        Options.explicitVariableDeclarations = false;
        UseSystemApi api = UseSystemApi.create(loadOk(PLAIN), false);
        errors.getBuffer().setLength(0);
        MStatement statement = SoilCompiler.compileStatement(api.getSystem().model(), api.getSystem().state(),
                api.getSystem().getVariableEnvironment(), "v := 8", "<input>",
                new PrintWriter(errors, true), false);
        assertNotNull("an ordinary assignment must compile, but USE said: " + errors, statement);
    }

    // C10: the names stay free: a model that uses them as names loads and evaluates as before
    public void testNamesConstantsAndAssumeStayFree() throws Exception {
        MModel model = loadOk(KW);
        assertNotNull(model.getClass("constants"));
        UseSystemApi api = UseSystemApi.create(model, false);
        api.createObject("K", "x");
        api.setAttributeValue("x", "assume", "4");
        api.setAttributeValue("x", "constants", "1");
        assertEquals("5", api.evaluate("x.inc()").toString());
        assertEquals("Set{}", api.evaluate("constants.allInstances()").toString());
    }

    // C10: and the printed model with those names loads again
    public void testNamesStayFreeInThePrintedModel() {
        String once = printed(loadOk(KW));
        assertEquals(once, printed(loadOk(once)));
    }

    // C10: the names stay free beside a constants block
    public void testNamesStayFreeBesideAConstantsBlock() {
        MModel model = loadOk(
                "model T\n" +
                "constants\n" +
                "  N : Integer\n" +
                "class C\n" +
                "attributes\n" +
                "  assume : Integer\n" +
                "  constants : Integer\n" +
                "operations\n" +
                "  inc() : Integer = assume + constants + N\n" +
                "end\n");
        assertEquals("Integer", compileOk(model, "N + 1").type().toString());
    }

    // C11: info model prints the constants and the assumptions, with constant reads as bare names
    public void testInfoModelPrintsConstantsAndAssumptions() {
        String text = printed(loadOk(BANK));
        assertTrue(text, text.contains("constants\n  N : Integer\n  Names : Set(String)\n  Debug : Boolean\n"));
        assertTrue(text, text.contains("assume Positive :\n  (N > 0)\n"));
        assertTrue(text, text.contains("assume Enough :\n  (Names->size() <= N)\n"));
        assertTrue(text, text.indexOf("assume Positive") < text.indexOf("assume Enough"));
        assertTrue(text, text.contains("(self.balance <= N)"));
        assertTrue(text, text.indexOf("constants\n") < text.indexOf("class Account"));
    }

    // C11: the constants follow the enumerations
    public void testConstantsArePrintedAfterTheEnums() {
        String text = printed(loadOk(
                "model E\nenum Color { red, green }\nconstants\n  N : Integer\nclass C end\n"));
        int enumAt = text.indexOf("enum Color");
        int constantsAt = text.indexOf("constants\n");
        assertTrue(text, enumAt >= 0);
        assertTrue(text, constantsAt > enumAt);
    }

    // C11: the printed model loads again and prints the same
    public void testPrintedModelRoundTrips() {
        String once = printed(loadOk(BANK));
        MModel again = loadOk(once);
        assertEquals(once, printed(again));
        assertEquals("Integer", compileOk(again, "N + 1").type().toString());
        assertEquals("Set(String)", compileOk(again, "Names").type().toString());
    }

    // C12 control: a model without constants prints without them and round-trips
    public void testModelWithoutConstantsIsUnchanged() {
        String text = printed(loadOk(PLAIN));
        assertFalse(text, text.contains("constants"));
        assertFalse(text, text.contains("assume"));
        assertTrue(text, text.contains("enum Color"));
        assertEquals(text, printed(loadOk(text)));
    }

    // C12 control: a model without constants evaluates as before
    public void testModelWithoutConstantsEvaluates() throws Exception {
        UseSystemApi api = UseSystemApi.create(loadOk(PLAIN), false);
        api.createObject("C", "c");
        api.setAttributeValue("c", "n", "21");
        assertEquals("42", api.evaluate("c.twice()").toString());
        assertEquals("2", api.evaluate("1 + 1").toString());
    }
}
