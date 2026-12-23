/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2004 Mark Richters, University of Bremen
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

/*
// $Id: USECompilerTest.java 5574 2015-03-09 15:07:18Z fhilken $
 */
package org.tzi.use.parser;

import junit.framework.TestCase;
import org.tzi.use.config.Options;
import org.tzi.use.parser.ocl.OCLCompiler;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MDataType;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.uml.mm.commonbehavior.communications.MSignal;
import org.tzi.use.uml.ocl.expr.Evaluator;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.ocl.value.VarBindings;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemState;
import org.tzi.use.util.SuffixFileFilter;

import java.io.*;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 *  Test USECompiler class. The TestDriver reads all files with extension ".use"
 *  and processes them with the parser. If a file <code>t.use</code> contains
 *  expected errors there should be a file <code>t.fail</code> with the expected
 *  output messages. There are four possible results:
 *  <ol>
 *    <li> file parses ok and no failure file exists: PASSED.</li>
 *    <li> file parses ok and a failure file exists: FAILURE.</li>
 *    <li> file does not parse and a failure file exists: PASSED if the actual
 *    output matches the expected output from the failure file, otherwise
 *    FAILURE.</li>
 *    <li> file does not parse and no failure file exists: FAILURE.</li>
 *  </ol>
 *
 *
 * @created    May 21, 2004
 * @author     Mark Richters
 */

public class USECompilerTest extends TestCase {
    // Set this to true to see more details about what is tested.
    private static final boolean VERBOSE = false;
    private static final int EXPECTED = 49;

    private static File TEST_PATH;
    private static File EXAMPLES_PATH;
    private static File TEST_EXPR_FILE;

    static {
        try {
            TEST_PATH = resourceFolder("use.test.resources", "org/tzi/use/parser");
            EXAMPLES_PATH = resourceFolder("use.examples", "examples");
            TEST_EXPR_FILE = new File(TEST_PATH, "test_expr.in");
        } catch (NullPointerException | URISyntaxException e) {
            TEST_PATH = null;
            EXAMPLES_PATH = null;
            TEST_EXPR_FILE = null;
            fail("Folders including tests are missing!");
        }
    }

    /** The folder named by the system property, or else the class-path resource (Maven). */
    private static File resourceFolder(String property, String classpathResource) throws URISyntaxException {
        String path = System.getProperty(property);
        if (path != null) {
            return new File(path);
        }
        return new File(ClassLoader.getSystemResource(classpathResource).toURI());
    }

    // java.io has a StringWriter, but we need an OutputStream for
    // System.err
    class StringOutputStream extends OutputStream {
        private StringBuilder fBuffer = new StringBuilder();


        public void write(int b) {
            fBuffer.append((char) b);
        }


        public void reset() {
            fBuffer = new StringBuilder();
        }


        public String toString() {
            return fBuffer.toString();
        }
    }


    public void testSpecification() {
        Options.explicitVariableDeclarations = false;

        List<File> fileList = getFilesMatchingSuffix(".use", EXPECTED);
        // add all the example files which should have no errors
        File[] files = EXAMPLES_PATH.listFiles( new SuffixFileFilter(".use") );
        assertNotNull(files);
        fileList.addAll(Arrays.asList(files));

        // create a new stream for capturing output on stderr
        StringOutputStream errStr = new StringOutputStream();
        PrintWriter newErr = new PrintWriter(errStr);
        // compile each file and compare with expected result
        for (File specFile : fileList) {
            String specFileName = specFile.getName();
            try {
                MModel model = compileSpecification(specFile, newErr);
                File failFile = getFailFileFromUseFile(specFileName);

                if (failFile.exists()) {
                    if (model != null) {
                        failCompileSpecSucceededButErrorsExpected(specFileName, failFile);
                    } else {
                        if (!isErrorMessageAsExpected(failFile, errStr)) {
                            failCompileSpecFailedFailFileDiffers(specFileName, errStr, failFile);
                        }
                    }
                } else {
                    if (model == null) {
                        failCompileSpecFailedWithoutFailFile(specFileName, errStr, failFile);
                    }
                }
                if (VERBOSE) {
                    System.out.println(specFileName + ": PASSED.");
                }
                errStr.reset();
            } catch (FileNotFoundException e) {
                System.err.println(e.getMessage());
            }
        }
    }

    public void testRepeatedAnnotationNameIsRefused() {
        assertRefused("name.use", """
                model Name
                @view(colour="red") @view(colour="blue") @doc() @view()
                class Lamp
                attributes
                  lit : Boolean
                end
                """,
                "name.use:2:21: Annotation `@view' is repeated. An element takes each annotation once.",
                "name.use:2:49: Annotation `@view' is repeated. An element takes each annotation once.");
    }

    public void testRepeatedAnnotationKeyIsRefused() {
        assertRefused("key.use", """
                model Key
                class Lamp
                attributes
                  @view(colour="red", size="2", colour="red")
                  lit : Boolean
                end
                """,
                "key.use:4:32: Key `colour' is repeated in annotation `@view'. An annotation takes each key once.");

        // different values are refused like equal ones
        assertRefused("key.use", """
                model Key
                class Lamp
                attributes
                  @view(colour="red", colour="blue")
                  lit : Boolean
                end
                """,
                "key.use:4:22: Key `colour' is repeated in annotation `@view'. An annotation takes each key once.");

        // two copies of the same annotation are a repeated name
        assertRefused("key.use", """
                model Key
                class Lamp
                attributes
                  @tla(a="1") @tla(a="1")
                  lit : Boolean
                end
                """,
                "key.use:4:15: Annotation `@tla' is repeated. An element takes each annotation once.");
    }

    /** The model repeats an annotation at each of the 27 places where the grammar accepts one. */
    public void testRepeatedAnnotationNameIsRefusedOnEveryKindOfElement() throws IOException {
        assertRefusedAsListed("kinds-repeat");
    }

    /** The model repeats a key in an annotation at each of the 27 places where the grammar accepts one. */
    public void testRepeatedAnnotationKeyIsRefusedOnEveryKindOfElement() throws IOException {
        assertRefusedAsListed("kinds-repeatkey");
    }

    public void testAnnotationNamesAndKeysThatDifferInCaseAreKept() {
        MModel model = assertAccepted("""
                model Valid
                @view(colour="red") @Doc(text="a") @doc(text="b")
                class Lamp
                end
                @view(colour="red", Colour="blue")
                class Room
                end
                """);

        MClass lamp = model.getClass("Lamp");
        assertEquals(Set.of("view", "Doc", "doc"), lamp.getAllAnnotations().keySet());
        assertEquals("a", lamp.getAnnotationValue("Doc", "text"));
        assertEquals("b", lamp.getAnnotationValue("doc", "text"));
        assertEquals(Map.of("colour", "red", "Colour", "blue"),
                model.getClass("Room").getAnnotation("view").getValues());
    }

    public void testSameAnnotationOnDifferentElementsIsKept() {
        MModel model = assertAccepted("""
                model Valid
                dataType Point
                operations
                  Point(px : Integer)
                  @view(colour="datatype operation")
                  twice() : Integer = self.px + self.px
                end
                @view(colour="datatype")
                dataType Empty
                end
                @view(colour="signal")
                signal Ping
                attributes
                  @view(colour="signal attribute")
                  a : Integer
                end
                @view(colour="class") @doc(colour="same key")
                class Lamp
                attributes
                  @view(colour="lit")
                  lit : Boolean
                  @view(colour="dim")
                  dim : Boolean
                end
                """);

        MClass lamp = model.getClass("Lamp");
        assertEquals("class", lamp.getAnnotationValue("view", "colour"));
        assertEquals("same key", lamp.getAnnotationValue("doc", "colour"));
        assertEquals("lit", lamp.attribute("lit", false).getAnnotationValue("view", "colour"));
        assertEquals("dim", lamp.attribute("dim", false).getAnnotationValue("view", "colour"));

        // `info model' prints neither data types nor signals, so they are read from the model
        MDataType point = model.getDataType("Point");
        assertEquals("datatype operation", point.operation("twice", false).getAnnotationValue("view", "colour"));
        assertEquals("datatype", model.getDataType("Empty").getAnnotationValue("view", "colour"));
        MSignal ping = model.getSignal("Ping");
        assertEquals("signal", ping.getAnnotationValue("view", "colour"));
        assertEquals("signal attribute", ping.getAttribute("a").getAnnotationValue("view", "colour"));
    }

    public void testEmptyAnnotationIsKept() {
        MModel model = assertAccepted("""
                model Valid
                @doc()
                class Lamp
                end
                """);

        assertNotNull("@doc", model.getClass("Lamp").getAnnotation("doc"));
        assertEquals(Map.of(), model.getClass("Lamp").getAnnotation("doc").getValues());
    }

    private void assertRefused(String fileName, String source, String... errors) {
        assertRefused(fileName, source, List.of(errors));
    }

    /** Compiles {@code annotations/<name>.use} and expects the errors of {@code annotations/<name>.fail}. */
    private void assertRefusedAsListed(String name) throws IOException {
        File folder = new File(TEST_PATH, "annotations");
        assertRefused(name + ".use",
                Files.readString(new File(folder, name + ".use").toPath()),
                Files.readAllLines(new File(folder, name + ".fail").toPath()));
    }

    private void assertRefused(String fileName, String source, List<String> errors) {
        StringWriter actual = new StringWriter();
        MModel model = compileText(fileName, source, actual);

        assertEquals(errors, actual.toString().lines().toList());
        assertNull("a refused model", model);
    }

    private MModel assertAccepted(String source) {
        StringWriter errors = new StringWriter();
        MModel model = compileText("valid.use", source, errors);

        assertEquals("", errors.toString());
        assertNotNull("model", model);
        return model;
    }

    private MModel compileText(String fileName, String source, StringWriter errors) {
        return USECompiler.compileSpecification(
                new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)),
                fileName, new File(TEST_PATH, fileName).toURI(),
                new PrintWriter(errors, true), new ModelFactory());
    }

    public void testExpression() throws IOException {
        MModel model = new ModelFactory().createModel("Test");
        // read expressions and expected results from file
        BufferedReader in = new BufferedReader(new FileReader(TEST_EXPR_FILE));
        int lineNr = 0;

        while (true) {
            String line = in.readLine();
            lineNr++;

            if (line == null) {
                break;
            }
            if (line.startsWith("##")) {
                if (VERBOSE) {
                    System.out.println("testing " + line.substring(2).trim());
                }
                continue;
            }
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            StringBuilder expStr = new StringBuilder(line);
            while (true) {
                line = in.readLine();
                lineNr++;

                if (line == null) {
                    in.close();
                    throw new RuntimeException("missing result line");
                }
                if (line.startsWith("-> ")) {
                    break;
                }
                expStr.append(" ").append(line.trim());
            }
            String resultStr = line.substring(3);

            if (VERBOSE) {
                System.out.println("expression: " + expStr);
            }

            InputStream stream = new ByteArrayInputStream(expStr.toString().getBytes());

            Expression expr =
                    OCLCompiler.compileExpression(
                            model,
                            stream,
                            TEST_EXPR_FILE.toString(),
                            new PrintWriter(System.err),
                            new VarBindings());
            assertNotNull(expr + " compiles", expr);

            MSystemState systemState = new MSystem(model).state();

            Value val = new Evaluator().eval(expr, systemState);
            assertEquals(TEST_EXPR_FILE + ":" + lineNr + " evaluate: " + expStr, resultStr, val.toStringWithType());
        }

        in.close();
    }

    // A model whose import has a compile error does not load (issue 335).

    public void testImportWithSemanticErrorIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "importer.use", model("Importer", "Z", "import Lamp from \"type.use\""));

        assertRefused(compileFile(dir, "importer.use"),
                BROKEN_TYPE_ERROR,
                importError("importer.use:2:6", "type.use"));
    }

    public void testWildcardImportWithSemanticErrorIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "importer.use", model("Importer", "Z", "import * from \"type.use\""));

        assertRefused(compileFile(dir, "importer.use"),
                BROKEN_TYPE_ERROR,
                importError("importer.use:2:6", "type.use"));
    }

    public void testImportWithSyntaxErrorIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", """
                model BadType
                class Lamp
                attributes
                  lit Boolean
                end
                """);
        writeModel(dir, "importer.use", model("Importer", "Z", "import Lamp from \"type.use\""));

        assertRefused(compileFile(dir, "importer.use"),
                "<dir>/type.use:line 4:6 missing : at 'Boolean'",
                importError("importer.use:2:6", "type.use"));
    }

    public void testErrorTwoImportsDownIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "b.use", model("B", "B", "import Lamp from \"type.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import B from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                BROKEN_TYPE_ERROR,
                importError("<dir>/b.use:2:6", "type.use"),
                importError("main.use:2:6", "b.use"));
    }

    public void testBrokenFileReachedByTwoImportsOfTheMainModelIsReportedOnce() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "b.use", model("B", "B", "import Lamp from \"type.use\""));
        writeModel(dir, "c.use", model("C", "C", "import Lamp from \"type.use\""));
        writeModel(dir, "main.use",
                model("Main", "Z", "import B from \"b.use\"", "import C from \"c.use\""));

        assertRefused(compileFile(dir, "main.use"),
                BROKEN_TYPE_ERROR,
                importError("<dir>/b.use:2:6", "type.use"),
                importError("main.use:3:6", "b.use"),
                importError("<dir>/c.use:2:6", "type.use"),
                importError("main.use:3:6", "c.use"));
    }

    public void testBrokenFileReachedTwiceBelowOneImportIsNoCycle() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "b.use", model("B", "B", "import Lamp from \"type.use\""));
        writeModel(dir, "c.use", model("C", "C", "import Lamp from \"type.use\""));
        writeModel(dir, "a.use",
                model("A", "A", "import B from \"b.use\"", "import C from \"c.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import A from \"a.use\""));

        assertRefused(compileFile(dir, "main.use"),
                BROKEN_TYPE_ERROR,
                importError("<dir>/b.use:2:6", "type.use"),
                importError("<dir>/a.use:3:6", "b.use"),
                importError("<dir>/c.use:2:6", "type.use"),
                importError("<dir>/a.use:3:6", "c.use"),
                importError("main.use:2:6", "a.use"));
    }

    public void testSameBrokenImportTwiceReportsTheFileOnce() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", BROKEN_TYPE);
        writeModel(dir, "main.use",
                model("Main", "Z", "import Lamp from \"type.use\"", "import Lamp from \"type.use\""));

        assertRefused(compileFile(dir, "main.use"),
                BROKEN_TYPE_ERROR,
                importError("main.use:3:6", "type.use"),
                importError("main.use:3:6", "type.use"));
    }

    public void testMissingFileOneImportDownIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "b.use", model("B", "B", "import X from \"no.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import B from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "<dir>/b.use:2:6: Could not import model at specified file path: no.use.",
                importError("main.use:2:6", "b.use"));
    }

    public void testImportPathThatIsAFolderIsRefused() throws IOException {
        Path dir = importFolder();
        Files.createDirectory(dir.resolve("dir.use")).toFile().deleteOnExit();
        writeModel(dir, "main.use", model("Main", "Z", "import X from \"dir.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "Is a directory",
                importError("main.use:2:6", "dir.use"));
    }

    public void testCycleOfThreeFilesIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "main.use", model("Main", "Z", "import B from \"b.use\""));
        writeModel(dir, "b.use", model("B", "B", "import C from \"c.use\""));
        writeModel(dir, "c.use", model("C", "C", "import Z from \"main.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "Cycle detected in model imports for model C.",
                importError("<dir>/b.use:2:6", "c.use"),
                importError("main.use:2:6", "b.use"));
    }

    public void testImportedFileThatImportsItselfIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "b.use", model("B", "B", "import B from \"b.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import B from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "Cycle detected in model imports for model B.",
                importError("main.use:2:6", "b.use"));
    }

    public void testImportedFileWithOnlyAWarningLoads() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "warn.use", """
                model Warn
                class Box
                attributes
                  s : Set(Integer)
                  n : Integer
                constraints
                  inv odd: self.s->includes('x')
                  inv single: self.n->isDefined()
                end
                """);
        writeModel(dir, "main.use", model("Main", "Z", "import Box from \"warn.use\""));

        Compilation result = compileFile(dir, "main.use");

        // The warning of `odd' goes to Log; the one of `single' is among the compiler's messages.
        assertEquals(List.of("<dir>/warn.use:8:22: Warning: application of `isDefined' to a single value "
                + "should be done with `.' instead of `->'."), result.messages());
        assertNotNull(result.model());
    }

    public void testMissingFileNamedByTheMainModelGivesOneLine() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "main.use", model("Main", "Z", "import X from \"no.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Could not import model at specified file path: no.use.");
    }

    public void testMissingElementNamedByTheMainModelGivesOneLine() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "type.use", model("Type", "Lamp"));
        writeModel(dir, "main.use", model("Main", "Z", "import Missing from \"type.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "Could not find element for imported symbol: Missing in model Type.");
    }

    public void testImportsReachingTwoFilesWithTheSameModelNameLoad() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "x.use", model("Same", "X"));
        writeModel(dir, "y.use", model("Same", "Y"));
        writeModel(dir, "d.use", model("D", "D", "import Y from \"y.use\""));
        writeModel(dir, "c.use", model("C", "C", "import D from \"d.use\"", "import Y from \"y.use\""));
        writeModel(dir, "b.use", model("B", "B", "import X from \"x.use\""));
        writeModel(dir, "a.use", model("A", "A", "import B from \"b.use\"", "import C from \"c.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import A from \"a.use\""));

        Compilation result = compileFile(dir, "main.use");

        assertEquals(List.of(), result.messages());
        assertNotNull(result.model());
        assertNotNull(result.model().getClass("A"));
    }

    public void testNineFilesThatImportEachOtherAreRefusedQuickly() throws IOException {
        Path dir = importFolder();
        for (int i = 0; i < 9; i++) {
            List<String> imports = new ArrayList<>();
            for (int j = 0; j < 9; j++) {
                if (i != j) {
                    imports.add("import C" + j + " from \"f" + j + ".use\"");
                }
            }
            writeModel(dir, "f" + i + ".use", model("M" + i, "C" + i, imports.toArray(new String[0])));
        }

        long start = System.nanoTime();
        Compilation result = compileFile(dir, "f0.use");
        long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);

        assertNull("the model must not load", result.model());
        assertTrue("lines printed: " + result.messages().size(), result.messages().size() < 300);
        assertTrue("seconds taken: " + seconds, seconds < 10);
    }

    // An import brings in what its elements need, or USE refuses it (issue 345).

    public void testNamedAssociationClassWithAnEndThatIsNotImportedIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib
                class Owner
                end
                class Car
                end
                associationclass Owns between
                  Owner[*] role owner
                  Car[*] role car
                end
                """);
        writeModel(dir, "main.use", model("Main", "Z", "import {Owner, Owns} from \"lib.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Could not import `Owns' from model Lib: its association end `Car' is not imported.");
    }

    public void testNamedAssociationWithAnEndFromAnotherFileIsRefused() throws IOException {
        Path dir = importFolder();
        writeAssociationWithAnEndFromAnotherFile(dir);
        writeModel(dir, "main.use", model("Main", "Z", "import {Q, R} from \"mid.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Could not import `R' from model Mid: its association end `P' is declared in model D.");
    }

    public void testNamedElementThatTheFileOnlyImportsIsRefused() throws IOException {
        Path dir = importFolder();
        writeAssociationWithAnEndFromAnotherFile(dir);
        writeModel(dir, "main.use", model("Main", "Z", "import P from \"mid.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Could not import `P' from model Mid: it is declared in model D.");
    }

    public void testEnumerationOfOneNameInTwoFilesIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", ENUM_HUE, "Car"));
        writeModel(dir, "main.use",
                model("Main", "Z", "import Wall from \"a.use\"", "import Car from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': La and Lb.");
    }

    public void testDataTypeOfOneNameInTwoFilesIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", DATA_TYPE_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", DATA_TYPE_HUE, "Car"));
        writeModel(dir, "main.use",
                model("Main", "Z", "import Wall from \"a.use\"", "import Car from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': La and Lb.");
    }

    public void testTypeOfOneNameThatBothImportsNameIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", ENUM_HUE, "Car"));
        writeModel(dir, "main.use",
                model("Main", "Z", "import {Wall, Hue} from \"a.use\"", "import {Car, Hue} from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': La and Lb.");
    }

    public void testTypeOfOneNameBehindWildcardImportsIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", DATA_TYPE_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", DATA_TYPE_HUE, "Car"));
        writeModel(dir, "main.use",
                model("Main", "Z", "import * from \"a.use\"", "import * from \"b.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': La and Lb.");
    }

    public void testTypeOfOneNameAtTheSecondLevelIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "c.use", typeModel("Lc", ENUM_HUE, "Car"));
        writeModel(dir, "mid.use", model("Mid", "M", "import Car from \"c.use\""));
        writeModel(dir, "main.use",
                model("Main", "Z", "import Wall from \"a.use\"", "import M from \"mid.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': La and Lc.");
    }

    public void testTypeOfOneNameInTwoFilesOfOneModelNamePrintsThatNameTwice() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "x.use", typeModel("Same", ENUM_HUE, "Wall"));
        writeModel(dir, "y.use", typeModel("Same", ENUM_HUE, "Car"));
        writeModel(dir, "midx.use", model("Mx", "X", "import Wall from \"x.use\""));
        writeModel(dir, "midy.use", model("My", "Y", "import Car from \"y.use\""));
        writeModel(dir, "main.use",
                model("Main", "Z", "import X from \"midx.use\"", "import Y from \"midy.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Two models declare the type `Hue': Same and Same.");
    }

    public void testEnumerationOfTheMainModelAndOfAnImportIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "la.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "m.use", "import Wall from \"la.use\"\n" + typeModel("Main", ENUM_HUE, "Z"));

        assertRefused(compileFile(dir, "m.use"),
                "m.use:2:6: Two models declare the type `Hue': La and Main.");
    }

    public void testDataTypeOfTheMainModelAndOfAnImportIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "la.use", typeModel("La", DATA_TYPE_HUE, "Wall"));
        writeModel(dir, "m.use", "import Wall from \"la.use\"\n" + typeModel("Main", DATA_TYPE_HUE, "Z"));

        assertRefused(compileFile(dir, "m.use"),
                "m.use:2:6: Two models declare the type `Hue': La and Main.");
    }

    public void testTypeOfTheMainModelAndOfAFileAtTheSecondLevelIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "la.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "mid.use", model("Mid", "M", "import Wall from \"la.use\""));
        writeModel(dir, "m.use", "import M from \"mid.use\"\n" + typeModel("Main", ENUM_HUE, "Z"));

        assertRefused(compileFile(dir, "m.use"),
                "m.use:2:6: Two models declare the type `Hue': La and Main.");
    }

    public void testEnumerationThatTheImportBringsInCannotBeDeclaredAgain() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "la.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "m.use", "import {Wall, Hue} from \"la.use\"\n" + typeModel("Main", ENUM_HUE, "Z"));

        assertRefused(compileFile(dir, "m.use"),
                "m.use:3:5: Redefinition of `Hue'.");
    }

    public void testDataTypeThatTheImportBringsInCannotBeDeclaredAgain() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "la.use", typeModel("La", DATA_TYPE_HUE, "Wall"));
        writeModel(dir, "m.use", "import {Wall, Hue} from \"la.use\"\n" + typeModel("Main", DATA_TYPE_HUE, "Z"));

        assertRefused(compileFile(dir, "m.use"),
                "m.use:3:9: Redefinition of `Hue'.");
    }

    public void testImportedFileThatReachesTwoTypesOfOneNameIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", ENUM_HUE, "Car"));
        writeModel(dir, "midb.use",
                model("Mid", "M", "import Wall from \"a.use\"", "import Car from \"b.use\""));
        writeModel(dir, "main.use", model("Main", "Z", "import M from \"midb.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "<dir>/midb.use:3:6: Two models declare the type `Hue': La and Lb.",
                importError("main.use:2:6", "midb.use"));
    }

    public void testImportedFileThatDeclaresATypeOfItsOwnImportIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "midb.use", "import Wall from \"a.use\"\n" + typeModel("Mid", ENUM_HUE, "M"));
        writeModel(dir, "main.use", model("Main", "Z", "import M from \"midb.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "<dir>/midb.use:2:6: Two models declare the type `Hue': La and Mid.",
                importError("main.use:2:6", "midb.use"));
    }

    public void testEnumerationDataTypeAndClassOfOneNameInThreeFilesLoad() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", typeModel("La", ENUM_HUE, "Wall"));
        writeModel(dir, "b.use", typeModel("Lb", DATA_TYPE_HUE, "Car"));
        writeModel(dir, "c.use", model("Lc", "Hue"));
        writeModel(dir, "main.use", model("Main", "Z",
                "import Wall from \"a.use\"", "import Car from \"b.use\"", "import Hue from \"c.use\""));

        Compilation result = compileFile(dir, "main.use");

        assertEquals(List.of(), result.messages());
        assertNotNull(result.model());
    }

    public void testTypesOfOneFileReachedByTwoPathsLoad() throws IOException {
        Path dir = importFolder();
        Files.createDirectory(dir.resolve("sub")).toFile().deleteOnExit();
        writeModel(dir, "t.use", "model T\n" + ENUM_HUE + DATA_TYPE_TONE + "class Leaf\nend\n");
        writeModel(dir, "b.use", model("B", "B", "import Leaf from \"t.use\""));
        writeModel(dir, "c.use", model("C", "C", "import Leaf from \"sub/../t\""));
        writeModel(dir, "main.use",
                model("Main", "Z", "import B from \"b.use\"", "import C from \"c.use\""));

        Compilation result = compileFile(dir, "main.use");

        assertEquals(List.of(), result.messages());
        assertNotNull(result.model());
    }

    private static final String ENUM_HUE = "enum Hue { red, blue }\n";

    private static final String DATA_TYPE_HUE = "dataType Hue\noperations\n  Hue(x : Integer)\nend\n";

    private static final String DATA_TYPE_TONE = "dataType Tone\noperations\n  Tone(x : Integer)\nend\n";

    private static String typeModel(String name, String typeDeclaration, String className) {
        return "model " + name + "\n" + typeDeclaration + "class " + className + "\nend\n";
    }

    /** Model D declares P; model Mid imports P, and declares Q and the association R between P and Q. */
    private static void writeAssociationWithAnEndFromAnotherFile(Path dir) throws IOException {
        writeModel(dir, "d.use", model("D", "P"));
        writeModel(dir, "mid.use", """
                import P from "d.use"
                model Mid
                class Q
                end
                association R between
                  P[*] role p
                  Q[*] role q
                end
                """);
    }

    public void testConstantThatTheMainModelDeclaresAndAnImportBringsInIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", CONSTANT_MODEL);
        writeModel(dir, "main.use", """
                import A from "a.use"
                model Main
                constants
                  N : Integer
                class Z
                end
                """);

        assertRefused(compileFile(dir, "main.use"),
                "main.use:4:2: Constant `N' is already declared in an imported model.");
    }

    public void testImportedConstantWithTheNameOfAnAttributeOfTheMainModelIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", CONSTANT_MODEL);
        writeModel(dir, "main.use", """
                import A from "a.use"
                model Main
                class Z
                attributes
                  N : Integer
                end
                """);

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Imported constant `N' has the name of an attribute or role of class `Z'.");
    }

    public void testImportedConstantWithTheNameOfARoleOfTheMainModelIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", CONSTANT_MODEL);
        writeModel(dir, "main.use", """
                import A from "a.use"
                model Main
                class Z
                end
                class W
                end
                association Uses between
                  Z[*] role z
                  W[*] role N
                end
                """);

        assertRefused(compileFile(dir, "main.use"),
                "main.use:2:6: Imported constant `N' has the name of an attribute or role of class `Z'.");
    }

    public void testImportedConstantWithTheNameOfAnAttributeOfAnImportedClassIsRefused() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "a.use", CONSTANT_MODEL);
        writeModel(dir, "z.use", "model Lz\nclass Z\nattributes\n  N : Integer\nend\n");
        writeModel(dir, "main.use",
                model("Main", "Y", "import A from \"a.use\"", "import Z from \"z.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "main.use:3:6: Imported constant `N' has the name of an attribute or role of class `Z'.");
    }

    public void testConstantNamedInAnImportListIsNotAnElement() throws IOException {
        Path dir = importFolder();
        writeModel(dir, "lib.use", CONSTANT_MODEL);
        writeModel(dir, "main.use", model("Main", "Z", "import N from \"lib.use\""));

        assertRefused(compileFile(dir, "main.use"),
                "Could not find element for imported symbol: N in model La.");
    }

    private static final String CONSTANT_MODEL = """
            model La
            constants
              N : Integer
            class A
            attributes
              x : Integer
            end
            constraints
            context A inv underN: self.x < N
            """;

    private static final String BROKEN_TYPE = """
            model BadType
            class Lamp
            attributes
              lit : Missing
            end
            """;

    private static final String BROKEN_TYPE_ERROR = "<dir>/type.use:4:8: Expected type name, found `Missing'.";

    /** The model, or null when USE refuses it, and the printed lines with the folder written as {@code <dir>}. */
    private record Compilation(MModel model, List<String> messages) {
    }

    private static String importError(String position, String path) {
        return position + ": Could not import model at specified file path: " + path
                + ". The imported model has errors.";
    }

    private static String model(String name, String className, String... imports) {
        StringBuilder text = new StringBuilder();
        for (String statement : imports) {
            text.append(statement).append('\n');
        }
        return text.append("model ").append(name).append("\nclass ").append(className).append("\nend\n").toString();
    }

    private static Path importFolder() throws IOException {
        Path dir = Files.createTempDirectory("use-imports-");
        dir.toFile().deleteOnExit();
        return dir;
    }

    private static void writeModel(Path dir, String fileName, String text) throws IOException {
        Files.writeString(dir.resolve(fileName), text).toFile().deleteOnExit();
    }

    /** Compiles as USE does at its start: the main model keeps its short name, imported files get full paths. */
    private static Compilation compileFile(Path dir, String fileName) throws IOException {
        StringWriter messages = new StringWriter();
        Path file = dir.resolve(fileName);
        try (InputStream in = Files.newInputStream(file)) {
            MModel model = USECompiler.compileSpecification(in, fileName, file.toUri(),
                    new PrintWriter(messages, true), new ModelFactory());
            String folder = dir + File.separator;
            return new Compilation(model,
                    messages.toString().lines().map(line -> line.replace(folder, "<dir>/")).toList());
        }
    }

    private static void assertRefused(Compilation result, String... expectedMessages) {
        assertEquals(List.of(expectedMessages), result.messages());
        assertNull("the model must not load", result.model());
    }

    private File getFailFileFromUseFile(String specFileName) {
        // check for a failure file
        String failFileName =
                specFileName.substring(0, specFileName.length() - 4) + ".fail";
        return new File(TEST_PATH, failFileName);
    }


    private void failCompileSpecFailedWithoutFailFile(String specFileName, StringOutputStream errStr, File failFile) {
        // unexpected failure
        System.err.println("#######################");
        System.err.print(errStr.toString());
        System.err.println("#######################");
        fail(
                "compilation of "
                        + specFileName
                        + " had errors, but there is "
                        + "no file `"
                        + failFile.getName()
                        + "'.");
    }


    private void failCompileSpecFailedFailFileDiffers(String specFileName, StringOutputStream errStr, File failFile) {
        System.err.println("Expected: #############");

        try (BufferedReader failReader = new BufferedReader(new FileReader(failFile))){
            while (true) {
                String line = failReader.readLine();
                if (line == null) {
                    break;
                }
                System.err.println(line);
            }
        } catch (IOException ex) {
            System.err.println(ex.getMessage());
        }
        System.err.println("Got: ##################");
        System.err.print(errStr.toString());
        System.err.println("#######################");
        fail(
                "compilation of "
                        + specFileName
                        + " had errors, "
                        + "but the expected error output differs.");
    }


    private void failCompileSpecSucceededButErrorsExpected(String specFileName, File failFile) {
        fail(
                "compilation of "
                        + specFileName
                        + " succeeded, "
                        + "but errors were expected (see "
                        + failFile
                        + ").");
    }

    private boolean isErrorMessageAsExpected(File failFile, StringOutputStream errStr) {
        List<String> actualErrors = Arrays.stream(errStr.toString().split("\n|(\r\n)"))
                .toList();

        try (Stream<String> lines = Files.lines(failFile.toPath())) {
            List<String> expectedErrors = lines.toList();
            return actualErrors.equals(expectedErrors);
        } catch (IOException e) {
            return false;
        }
    }

    private String normalizePaths(String line) {
        return line.replace(TEST_PATH.toString(), "<MODEL_PATH>");
    }

    private List<File> getFilesMatchingSuffix(String suffix, int expected) {
        List<File> fileList = new ArrayList<File>();
        File dir = new File(TEST_PATH.toURI());
        File[] files = dir.listFiles( new SuffixFileFilter(suffix) );
        assertNotNull(files);
        fileList.addAll(Arrays.asList(files));

        // make sure we don't silently miss the input files
        assertEquals(
                "make sure that all test files can be found "
                        + " (or update expected number if you have added test files)",
                expected,
                fileList.size());

        return fileList;
    }


    private MModel compileSpecification(File specFile, PrintWriter newErr) throws FileNotFoundException {
        MModel result = null;

        try (FileInputStream specStream = new FileInputStream(specFile)){
            // Models with imports currently need absolute paths as the file name.
            String inName = specFile.getName();
            result = USECompiler.compileSpecification(specStream,
                    inName, specFile.toPath().toUri(), newErr, new ModelFactory());
        } catch (IOException e) {
            // This can be ignored
            e.printStackTrace();
        }

        return result;
    }

}
