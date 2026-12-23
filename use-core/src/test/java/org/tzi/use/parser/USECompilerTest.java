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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
