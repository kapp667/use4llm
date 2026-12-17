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

package org.tzi.use.util;

import java.io.PrintStream;
import java.text.DateFormat;
import java.util.Date;

/** 
 * Class Log provides a set of static methods for writing log messages on output
 * streams.
 *
 * @author      Mark Richters
 */
public final class Log {

    private static PrintStream fOut = System.out;
    private static PrintStream fErr = System.err;
    private static PrintStream fDbg = System.out;

    private static DateFormat fDateFormat = null;

    private static boolean fVerbose = false;
    private static boolean fPrintTime = false;
    private static boolean fTrace = false;
    private static boolean fPrintStackTraces = true;
    private static boolean fDidOutput = false;
    private static boolean fErrorReported = false;
    private static int fLargestStatus = 0;
    private static boolean showWarnings = true;
    private static boolean fDebug = false;
    
	// utility class
    private Log() {
    }
    
    /**
     * Sets verbose flag. Determines whether verbose messages are printed.
     */
    public static void setVerbose(boolean onOff) {
        fVerbose = onOff;
    }

    public static boolean isVerbose() {
        return fVerbose;
    }

    public static boolean isShowWarnings() {
		return showWarnings;
	}


	public static void setShowWarnings(boolean showWarnings) {
		Log.showWarnings = showWarnings;
	}

    /**
     * Sets print time flag. Determines whether messages are prefixed with the
     * current time.
     */
    public static void setPrintTime(boolean onOff) {
        fPrintTime = onOff;
    }

    public static boolean isPrintingTime() {
        return fPrintTime;
    }

    /**
     * Sets trace flag. Determines whether trace messages are printed.
     */
    public static void setTrace(boolean onOff) {
        fTrace = onOff;
    }

    public static boolean isTracing() {
        return fTrace;
    }

    /**
     * Turns printing of stack traces on/off.
     */
    public static void setPrintStackTrace(boolean onOff) {
        fPrintStackTraces = onOff;
    }

    public static boolean isPrintingStackTraces() {
        return fPrintStackTraces;
    }

    /**
     * Resets flag indicating that output occurred. Flag is set by output
     * methods. After some complex operations clients can ask if some output
     * occurred without bothering about verbosity settings.
     */
    public static void resetOutputFlag() {
        fDidOutput = false;
    }

    public static boolean didOutput() {
        return fDidOutput;
    }

    /**
     * Sets debug flag. Determines whether debug messages are printed.
     */
    public static void setDebug(boolean onOff) {
    	fDebug = onOff;
    }

    public static boolean isDebug() {
    	return fDebug;
    }

    public static PrintStream out() {
        return fOut;
    }

    /**
     * Output routines.
     */
    public static synchronized void println(String s) {
        if (fPrintTime ) {
            if (fDateFormat == null )
                fDateFormat = DateFormat.getTimeInstance(DateFormat.MEDIUM);
            fOut.print(fDateFormat.format(new Date()) + ": ");
        }
        fOut.println(s);
        fDidOutput = true;
    }
    
    public static synchronized void print(String s) {
        fOut.print(s);
        fDidOutput = true;
    }
    
    public static synchronized void println() {
        fOut.println();
        fDidOutput = true;
    }
     
    /**
     * Print messages only if verbose flag is on.
     */
    public static synchronized void verbose(String s) {
        if (fVerbose )
            println(s);
    }

    /**
     * Print messages only if trace flag is on.
     */
    public static synchronized void trace(String msg) {
        if (fTrace )
            println("* " + msg);
    }

    public static synchronized void trace(Object location, String msg) {
        trace(location, msg, false);
    }

    public static synchronized void trace(Object location, String msg, boolean flush) {
        if (fTrace) {
            String className = location.getClass().getName();
            if (className.startsWith("org.tzi.use") )
                className = className.substring("org.tzi.use".length());
            println("* " + className + ": " + msg);
            if (flush) {
                fOut.flush();
            }
        }
    }

    /**
     * Print error messages.
     */
    public static synchronized void error(String s) {
        fErr.println("Error: " + s);
        fDidOutput = true;
        fErrorReported = true;
    }

    /**
     * Prints an error that carries its own exit status for a quiet run, from 3 to 125. A command uses it to report an
     * outcome that a script must tell apart from USE's own errors, which {@link #error(String)} reports with status 2.
     *
     * @throws IllegalArgumentException if the status is outside 3 to 125
     */
    public static synchronized void error(String s, int status) {
        if (status < 3 || status > 125) {
            throw new IllegalArgumentException("exit status " + status + " is outside 3 to 125");
        }
        fErr.println("Error: " + s);
        fDidOutput = true;
        fLargestStatus = Math.max(fLargestStatus, status);
    }

    /**
     * The exit status of a quiet run: 2 when an error with no status was reported, else the largest status reported,
     * else 1 when the final check failed, else 0.
     */
    public static synchronized int quietExitStatus(boolean finalCheckPassed) {
        return quietExitStatus(fErrorReported, fLargestStatus, finalCheckPassed);
    }

    /** The rule of {@link #quietExitStatus(boolean)}, given the facts of a run. */
    static int quietExitStatus(boolean errorWithoutStatus, int largestStatus, boolean finalCheckPassed) {
        if (errorWithoutStatus) {
            return 2;
        }
        if (largestStatus != 0) {
            return largestStatus;
        }
        return finalCheckPassed ? 0 : 1;
    }

    public static synchronized void error(Object location, String msg) {
        String className = location.getClass().getName();
        String err = "error in " + className + ": " + msg;

        fErr.println(err);
        fErrorReported = true;
    }

    public static synchronized void error(Exception e) {
        String className = e.getClass().getName();
        String err = "exception " + className + ": " + e.getMessage();

        fErr.println(err);

        if (fPrintStackTraces ) {
            e.printStackTrace();
        }
        fDidOutput = true;
        fErrorReported = true;
    }

    public static synchronized void error(String s, Exception e) {
        String className = e.getClass().getName();
        String err = "exception " + className + ": " + s + " reason: " + e.getMessage();

        fErr.println(err);

        if ( fPrintStackTraces ) {
            e.printStackTrace();
        }

        fDidOutput = true;
        fErrorReported = true;
    }

    /**
     * Records that an error happened without printing anything, for errors
     * that were already written to the error stream by another component.
     */
    public static synchronized void markError() {
        fErrorReported = true;
    }

    /**
     * Returns {@code true} if {@link #error} or {@link #markError} was called
     * since the program started. Warnings do not count.
     */
    public static synchronized boolean isErrorReported() {
        return fErrorReported;
    }

	public static synchronized void warn(String string) {
		if (Log.isShowWarnings()) {
			Log.println(string);
		}
	}
		
    /**
     * Print debug messages.
     */
    public static synchronized void debug(String s) {
		if (fDebug) {
		    fDbg.println("Debug: " + s);
		    fDidOutput = true;
		}
	}

}
