package org.tzi.use.parser.soil;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.sys.soil.MProcessStep;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Tests which operations a process calls as PlusCal procedures, and the labelling
 * rules that the body of a procedure has to meet. What the shell prints for a
 * process that calls a procedure is covered by the shell tests t226 to t230.
 *
 * The new methods of {@link MProcessStep} are read by name through reflection, so
 * that this class compiles, and the rest of the module's tests run, on a build
 * that does not have them yet.
 */
public class ProcedureOperationTest extends TestCase {

    private static final String LOCK = String.join("\n",
            "model Proc",
            "class Lock",
            "attributes",
            "  free : Boolean",
            "  n : Integer",
            "operations",
            "  acquire()",
            "  begin",
            "    label Acq: await self.free;",
            "    self.free := false",
            "  end",
            "  add(k : Integer)",
            "  begin",
            "    declare t : Integer;",
            "    label Read: t := self.n;",
            "    label Write: self.n := t + k",
            "  end",
            "  release()",
            "  begin",
            "    label Rel: self.free := true",
            "  end",
            "  plain()",
            "  begin",
            "    self.n := self.n + 10",
            "  end",
            "  waits()",
            "  begin",
            "    await self.free",
            "  end",
            "  late()",
            "  begin",
            "    self.n := 1;",
            "    label L: self.n := 2",
            "  end",
            "  loop()",
            "  begin",
            "    declare x : Integer;",
            "    label L: x := 0;",
            "    while x < 2 do x := x + 1 end",
            "  end",
            "end",
            "class Inc",
            "attributes",
            "  l : Lock",
            "operations",
            "  process run()",
            "  begin",
            "    label Start: self.l.acquire()",
            "  end",
            "end",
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

    private MModel load() {
        errors.getBuffer().setLength(0);
        MModel model = USECompiler.compileSpecification(LOCK, "proc.use", new PrintWriter(errors), new ModelFactory());
        assertNotNull("USE said: " + errors, model);
        return model;
    }

    private static MOperation operation(MModel model, String cls, String name) {
        MOperation op = model.getClass(cls).operation(name, false);
        assertNotNull("operation " + cls + "::" + name, op);
        return op;
    }

    private static Object procedureCheck(String method, Object argument, Class<?> parameter) throws Exception {
        return MProcessStep.class.getMethod(method, parameter).invoke(null, argument);
    }

    private static Object isProcedure(MOperation op) throws Exception {
        return procedureCheck("isProcedure", op, MOperation.class);
    }

    public void testOperationsWithALabelAreProcedures() throws Exception {
        MModel model = load();
        for (String name : new String[] {"acquire", "add", "release"}) {
            assertEquals(name, Boolean.TRUE, isProcedure(operation(model, "Lock", name)));
        }
    }

    public void testOperationsWithoutALabelAreNoProcedures() throws Exception {
        MModel model = load();
        for (String name : new String[] {"plain", "waits"}) {
            assertEquals(name, Boolean.FALSE, isProcedure(operation(model, "Lock", name)));
        }
    }

    public void testProcedureBodyMustStartWithALabel() throws Exception {
        MModel model = load();
        assertEquals("the body of a procedure must start with a label",
                procedureCheck("checkProcedureBody", operation(model, "Lock", "late").getStatement(),
                        org.tzi.use.uml.sys.soil.MStatement.class));
    }

    public void testProcedureBodyWithLabelsAndNoLoopIsAccepted() throws Exception {
        MModel model = load();
        assertNull(procedureCheck("checkProcedureBody", operation(model, "Lock", "add").getStatement(),
                org.tzi.use.uml.sys.soil.MStatement.class));
    }

    public void testWhileInProcedureMustBeLabelled() throws Exception {
        MModel model = load();
        assertEquals("a while loop in a procedure body must be labelled",
                procedureCheck("checkProcedureBody", operation(model, "Lock", "loop").getStatement(),
                        org.tzi.use.uml.sys.soil.MStatement.class));
    }

    /** The rules of a process body keep their messages: "process", not "procedure". */
    public void testProcessBodyChecksAreUnchanged() {
        MModel model = load();
        assertEquals("the body of a process operation must start with a label",
                MProcessStep.checkBody(operation(model, "Lock", "late").getStatement()));
        assertEquals("a while loop in a process body must be labelled",
                MProcessStep.checkBody(operation(model, "Lock", "loop").getStatement()));
        assertNull(MProcessStep.checkBody(operation(model, "Inc", "run").getStatement()));
    }
}
