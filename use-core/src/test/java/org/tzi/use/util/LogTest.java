package org.tzi.use.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Tests how {@link Log} turns the errors of a run into the exit status of {@code use -q}.
 *
 * <p>{@code Log} keeps its state in static fields and binds its error stream when the class
 * loads. The class therefore replaces {@code System.err} before the first use of {@code Log},
 * and the tests that read or change that state run in a fixed order, from a state with no
 * error. The unit target runs each test class in its own JVM.</p>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class LogTest {

    private static final ByteArrayOutputStream ERR = new ByteArrayOutputStream();

    static {
        System.setErr(new PrintStream(ERR, true, StandardCharsets.UTF_8));
    }

    private static final String NL = System.lineSeparator();

    /** Runs {@code action} and returns what it wrote to the error stream. */
    private static String printedBy(Runnable action) {
        int before = ERR.size();
        action.run();
        return ERR.toString(StandardCharsets.UTF_8).substring(before);
    }

    // The rule as a pure function of three facts:
    // an error with no status was logged, the largest status, the final check passed.

    @Test
    public void aRunWithNoErrorAndAPassingCheckExitsZero() {
        assertEquals(0, Log.quietExitStatus(false, 0, true));
    }

    @Test
    public void aRunWithNoErrorAndAFailedCheckExitsOne() {
        assertEquals(1, Log.quietExitStatus(false, 0, false));
    }

    @Test
    public void anErrorWithNoStatusExitsTwoWhateverElseHappened() {
        assertEquals(2, Log.quietExitStatus(true, 12, true));
        assertEquals(2, Log.quietExitStatus(true, 0, false));
        assertEquals(2, Log.quietExitStatus(true, 4, false));
    }

    @Test
    public void aReportedStatusIsTheExitStatusWhateverTheFinalCheckSays() {
        assertEquals(4, Log.quietExitStatus(false, 4, false));
        assertEquals(12, Log.quietExitStatus(false, 12, true));
    }

    // The same rule through the statuses that Log.error(String, int) reports.
    // The tests share the static state of Log, so each one starts from what the one before left.

    @Test
    @Order(1)
    public void aStatusedErrorPrintsLikeAnErrorButIsNotAnErrorWithNoStatus() {
        String statused = printedBy(() -> Log.error("same text", 4));
        assertEquals("Error: same text" + NL, statused);
        assertFalse(Log.isErrorReported());
        assertEquals(4, Log.quietExitStatus(true));
        assertEquals(4, Log.quietExitStatus(false));
    }

    @Test
    @Order(2)
    public void theLargestStatusIsKeptWhateverTheOrderOfTheReports() {
        Log.error("a", 12);
        assertEquals(12, Log.quietExitStatus(true));
        Log.error("b", 4);
        assertEquals(12, Log.quietExitStatus(true));
        assertEquals(12, Log.quietExitStatus(false));
    }

    @Test
    @Order(3)
    public void aStatusBelowThreeOrAboveOneHundredTwentyFiveIsRefusedAndPrintsNothing() {
        for (int status : new int[] {-1, 0, 1, 2, 126, 127, 255, Integer.MAX_VALUE}) {
            String printed = printedBy(() ->
                    assertThrows(IllegalArgumentException.class, () -> Log.error("never printed", status)));
            assertEquals("", printed, "status " + status);
        }
        assertEquals(12, Log.quietExitStatus(true));
    }

    @Test
    @Order(4)
    public void theStatusesThreeAndOneHundredTwentyFiveAreAccepted() {
        assertEquals("Error: low" + NL, printedBy(() -> Log.error("low", 3)));
        assertEquals("Error: high" + NL, printedBy(() -> Log.error("high", 125)));
        assertEquals(125, Log.quietExitStatus(true));
        assertFalse(Log.isErrorReported());
    }

    @Test
    @Order(5)
    public void anErrorWithNoStatusAfterStatusedOnesExitsTwo() {
        assertEquals("Error: plain" + NL, printedBy(() -> Log.error("plain")));
        assertTrue(Log.isErrorReported());
        assertEquals(2, Log.quietExitStatus(true));
        assertEquals(2, Log.quietExitStatus(false));
    }
}
