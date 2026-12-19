package org.tzi.use.kodkod.transform.ocl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.Test;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;

/**
 * A properties file fixes values of attributes in two ways: for one named object (o1_s = 2),
 * also when that object is listed under a subclass, and for the whole class (A_s = Set{2,Undefined}),
 * where Undefined is a value like another. The search must use the values the file gives:
 * the verdict is right for them, and a solution found holds them. It must never refuse in
 * silence a state that USE's check accepts, nor give a solution that ignores a value the file fixes.
 */
public class PropertiesAttributeValues_Test extends MvCommandSession {

	private static final String SUB = "model Sub\n"
			+ "class A\n"
			+ "attributes\n"
			+ "  s : Integer\n"
			+ "end\n"
			+ "class B < A\n"
			+ "end\n"
			+ "constraints\n"
			+ "context A inv sPositive: self.s > 0\n";

	private static final String SUB_BIG = SUB.replace("self.s > 0", "self.s > 6").replace("sPositive", "sBig");

	private static final String UNDEF = "model Und\n"
			+ "class A\n"
			+ "attributes\n"
			+ "  s : Integer\n"
			+ "end\n"
			+ "constraints\n"
			+ "context A inv sUndefined: self.s.isUndefined()\n";

	private static final String RANGE_5_8 = "Integer_min = 5\nInteger_max = 8\n";
	private static final String RANGE_0_3 = "Integer_min = 0\nInteger_max = 3\n";
	private static final String ONE_B = "A_min = 0\nA_max = 1\nB_min = 1\nB_max = 1\nB = Set{o1}\no1_s = 2\n";
	private static final String ONE_A = "A_min = 1\nA_max = 1\n";

	private static boolean satisfiable(String output) {
		return Pattern.compile("INFO (TRIVIALLY_)?SATISFIABLE").matcher(output).find();
	}

	private static boolean unsatisfiable(String output) {
		return Pattern.compile("INFO (TRIVIALLY_)?UNSATISFIABLE").matcher(output).find();
	}

	/** The values of attribute s of the objects of the class in the solution, as USE prints them. */
	private List<String> valuesOfS(String className) {
		List<String> values = new ArrayList<String>();
		for (MObject object : session.system().state().allObjects()) {
			if (object.cls().name().equals(className)) {
				Value value = object.state(session.system().state()).attributeValue("s");
				values.add(value.isUndefined() ? "Undefined" : value.toString());
			}
		}
		return values;
	}

	private void assertSolvedWith(String output, String className, String value) {
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, satisfiable(output));
		assertFalse(output, unsatisfiable(output));
		List<String> expected = new ArrayList<String>();
		expected.add(value);
		assertEquals(output, expected, valuesOfS(className));
		assertTrue(useCheckPasses());
	}

	private void assertUnsatisfiable(String output) {
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, unsatisfiable(output));
		assertFalse(output, satisfiable(output));
	}

	// claim 1.2.1: the value of an object listed under a subclass reaches the search, with no Integer range
	@Test
	public void anObjectOfASubclassKeepsItsValueWithNoIntegerRange() throws Exception {
		open(SUB);
		assertSolvedWith(validate(file("i176.properties", "[default]\n" + ONE_B)), "B", "2");
	}

	// claim 1.2.2: the fixed value 2 breaks s > 6, so the verdict is unsatisfiable
	@Test
	public void anObjectOfASubclassWhoseFixedValueBreaksAnInvariantIsUnsatisfiable() throws Exception {
		open(SUB_BIG);
		assertUnsatisfiable(validate(file("i176x.properties", "[default]\n" + RANGE_5_8 + ONE_B)));
	}

	// claim 1.2.3: the value 2 is outside the range 5..8, the solution holds 2 and not a value of the range
	@Test
	public void anObjectOfASubclassKeepsItsValueOutsideTheIntegerRange() throws Exception {
		open(SUB);
		assertSolvedWith(validate(file("i176r.properties", "[default]\n" + RANGE_5_8 + ONE_B)), "B", "2");
	}

	// claim 1.2.4, must keep working
	@Test
	public void anObjectOfTheClassItselfKeepsItsValueOutsideTheIntegerRange() throws Exception {
		open(SUB);
		assertSolvedWith(validate(file("i180r.properties",
				"[default]\n" + RANGE_5_8 + "A_min = 1\nA_max = 1\nB_min = 0\nB_max = 0\nA = Set{o1}\no1_s = 2\n")),
				"A", "2");
	}

	// claim 1.2.5, must keep working
	@Test
	public void anObjectOfASubclassKeepsItsValueInsideTheIntegerRange() throws Exception {
		open(SUB);
		assertSolvedWith(validate(file("i176int.properties", "[default]\n" + RANGE_0_3 + ONE_B)), "B", "2");
	}

	// claim 2.2.1
	@Test
	public void undefinedInAClassWideListIsNotACrashAndIsSearched() throws Exception {
		open(SUB);
		String path = file("i178.properties", "[default]\n" + RANGE_0_3
				+ "A_min = 1\nA_max = 1\nB_min = 0\nB_max = 0\nA_s = Set{2,Undefined}\n");
		String vc = configCheck(path);
		assertTrue(vc, vc.contains("Config default is valid."));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, satisfiable(output));
		assertFalse(output, unsatisfiable(output));
		assertEquals(output, 1, valuesOfS("A").size());
		assertTrue(useCheckPasses());
	}

	// claim 2.2.2
	@Test
	public void undefinedInAClassWideListCanBeChosenWhenTheBoundsAllowIt() throws Exception {
		open(UNDEF);
		assertSolvedWith(validate(file("iu3.properties",
				"[default]\n" + RANGE_0_3 + ONE_A + "A_s_min = 0\nA_s_max = -1\nA_s = Set{2,Undefined}\n")),
				"A", "Undefined");
	}

	// claim 2.2.3
	@Test
	public void undefinedIsAllowedByTheBoundsEvenWhenTheClassWideListDoesNotNameIt() throws Exception {
		open(UNDEF);
		assertSolvedWith(validate(file("iu4.properties",
				"[default]\n" + RANGE_0_3 + ONE_A + "A_s_min = 0\nA_s_max = -1\nA_s = Set{2}\n")),
				"A", "Undefined");
	}

	// claim 2.2.4: the default lower bound makes the value defined, so the invariant cannot hold
	@Test
	public void undefinedInAClassWideListWithTheDefaultBoundsIsUnsatisfiable() throws Exception {
		open(UNDEF);
		assertUnsatisfiable(validate(file("iu1.properties",
				"[default]\n" + RANGE_0_3 + ONE_A + "A_s = Set{2,Undefined}\n")));
	}

	// claim 2.2.4, must keep working
	@Test
	public void aClassWideListWithNoUndefinedAndTheDefaultBoundsIsUnsatisfiable() throws Exception {
		open(UNDEF);
		assertUnsatisfiable(validate(file("iu2.properties", "[default]\n" + RANGE_0_3 + ONE_A + "A_s = Set{2}\n")));
	}
}
