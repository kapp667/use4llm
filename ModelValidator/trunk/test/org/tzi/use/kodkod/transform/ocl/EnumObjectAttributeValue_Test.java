package org.tzi.use.kodkod.transform.ocl;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.regex.Pattern;

import org.junit.Test;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;

/**
 * A value that a configuration file gives to an attribute of one named object (c1_col = red)
 * must be searched as the enumeration literal it names, as the same value in the list of
 * the whole class (Car_col = Set{red}) already is. A name that is no literal of the
 * enumeration must be refused with an error that names the key, never ignored, and mv -vc
 * must not call such a file valid.
 */
public class EnumObjectAttributeValue_Test extends MvCommandSession {

	private static final String SPEC = "model Cars\n"
			+ "enum Color { red, green, blue }\n"
			+ "class Car\n"
			+ "attributes\n"
			+ "  col : Color\n"
			+ "  cols : Set(Color)\n"
			+ "end\n"
			+ "constraints\n"
			+ "context Car inv isRed: self.col = Color::red\n";

	private static final String ONE_CAR = "[default]\nCar_min = 1\nCar_max = 1\n";

	private static boolean hasVerdict(String output) {
		return output.contains("SATISFIABLE");
	}

	private static boolean unsatisfiable(String output) {
		return Pattern.compile("INFO (TRIVIALLY_)?UNSATISFIABLE").matcher(output).find();
	}

	private static boolean errorNaming(String output, String... parts) {
		for (String line : output.split("\n")) {
			if (!line.contains("ERROR")) {
				continue;
			}
			boolean all = true;
			for (String part : parts) {
				all &= line.contains(part);
			}
			if (all) {
				return true;
			}
		}
		return false;
	}

	private String valueOf(String attribute) {
		for (MObject object : session.system().state().allObjects()) {
			if (object.cls().name().equals("Car")) {
				Value value = object.state(session.system().state()).attributeValue(attribute);
				return value.toString();
			}
		}
		throw new AssertionError("no object of class Car");
	}

	private static boolean isLiteral(String value, String literal) {
		return Pattern.compile("(#|Color::)" + literal).matcher(value).matches();
	}

	// claim 1.2.1
	@Test
	public void aLiteralGivenToOneObjectIsSearchedAsThatLiteral() throws Exception {
		open(SPEC);
		String output = validate(file("sred.properties", ONE_CAR + "Car = Set{c1}\nc1_col = red\n"));
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, Pattern.compile("INFO (TRIVIALLY_)?SATISFIABLE").matcher(output).find());
		assertFalse(output, unsatisfiable(output));
		assertTrue(valueOf("col"), isLiteral(valueOf("col"), "red"));
		assertTrue(useCheckPasses());
	}

	// claim 1.2.2
	@Test
	public void aLiteralGivenToOneObjectThatBreaksTheInvariantGivesAnUnsatisfiableVerdict() throws Exception {
		open(SPEC);
		String output = validate(file("sgreen.properties", ONE_CAR + "Car = Set{c1}\nc1_col = green\n"));
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, unsatisfiable(output));
	}

	// claim 1.2.3
	@Test
	public void aSetOfLiteralsGivenToOneObjectIsSearchedAsThoseLiterals() throws Exception {
		open(SPEC);
		String output = validate(file("setred.properties",
				ONE_CAR + "Car = Set{c1}\nc1_col = red\nc1_cols = Set{red}\n"));
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, Pattern.compile("INFO (TRIVIALLY_)?SATISFIABLE").matcher(output).find());
		String cols = valueOf("cols");
		assertTrue(cols, Pattern.compile("Set\\{(#|Color::)red\\}").matcher(cols).matches());
		assertTrue(isLiteral(valueOf("col"), "red"));
		assertTrue(useCheckPasses());
	}

	// claim 1.2.4, must keep working
	@Test
	public void aLiteralGivenToTheWholeClassKeepsGivingTheLiteral() throws Exception {
		open(SPEC);
		String output = validate(file("dred.properties", ONE_CAR + "Car_col = Set{red}\n"));
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, Pattern.compile("INFO (TRIVIALLY_)?SATISFIABLE").matcher(output).find());
		assertTrue(isLiteral(valueOf("col"), "red"));
		assertTrue(useCheckPasses());
	}

	// claim 1.2.4, must keep working
	@Test
	public void aLiteralGivenToTheWholeClassThatBreaksTheInvariantKeepsGivingAnUnsatisfiableVerdict() throws Exception {
		open(SPEC);
		String output = validate(file("scalar.properties", ONE_CAR + "Car_col = Set{green}\nCar_cols = Set{green}\n"));
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, unsatisfiable(output));
	}

	// claim 2.6
	@Test
	public void aQualifiedLiteralInAClassListIsRefusedNamingTheKey() throws Exception {
		open(SPEC);
		String path = file("dqual.properties", ONE_CAR + "Car_col = Set{Color::red}\n");
		String vc = configCheck(path);
		assertFalse(vc, vc.contains("Config default is valid."));
		assertTrue(vc, errorNaming(vc, "Car_col", "Color::red"));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertTrue(output, errorNaming(output, "Car_col", "Color::red"));
		assertFalse(output, hasVerdict(output));
	}

	// claim 2.6
	@Test
	public void aNameThatIsNoLiteralOfTheEnumerationIsRefusedNamingTheKey() throws Exception {
		open(SPEC);
		String path = file("purple.properties", ONE_CAR + "Car = Set{c1}\nc1_col = purple\n");
		String vc = configCheck(path);
		assertFalse(vc, vc.contains("Config default is valid."));
		assertTrue(vc, errorNaming(vc, "c1_col", "purple"));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertTrue(output, errorNaming(output, "c1_col", "purple"));
		assertFalse(output, hasVerdict(output));
	}
}
