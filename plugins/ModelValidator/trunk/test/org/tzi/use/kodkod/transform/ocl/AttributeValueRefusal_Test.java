package org.tzi.use.kodkod.transform.ocl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.regex.Pattern;

import org.junit.Test;

/**
 * mv -vc and mv -validate must refuse a configuration file whose attribute values are no
 * values of the attribute type, or that puts one object into two classes of one hierarchy.
 * Each refusal is an error that names the key, and mv -vc must not call such a file valid.
 * A file that is right must go on being valid and searched.
 */
public class AttributeValueRefusal_Test extends MvCommandSession {

	private static final String SPEC = "model N\n"
			+ "class A\n"
			+ "attributes\n"
			+ "  s : Set(Integer)\n"
			+ "end\n"
			+ "class B < A\n"
			+ "end\n"
			+ "constraints\n"
			+ "context A inv hasTwo: self.s->includes(2)\n";

	private static final String ONE_A = "[default]\nA_min = 1\nA_max = 1\nB_min = 0\nB_max = 0\n";

	private static boolean hasVerdict(String output) {
		return output.contains("SATISFIABLE");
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

	private static boolean errorNamingWord(String output, String... words) {
		for (String line : output.split("\n")) {
			if (!line.contains("ERROR")) {
				continue;
			}
			boolean all = true;
			for (String word : words) {
				all &= Pattern.compile("\\b" + Pattern.quote(word) + "\\b").matcher(line).find();
			}
			if (all) {
				return true;
			}
		}
		return false;
	}

	private void assertBothRefuse(String properties, String... parts) throws Exception {
		open(SPEC);
		String path = file("c.properties", properties);
		String vc = configCheck(path);
		assertFalse(vc, vc.contains("Config default is valid."));
		assertTrue(vc, errorNaming(vc, parts));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertTrue(output, errorNaming(output, parts));
		assertFalse(output, hasVerdict(output));
		assertEquals(output, 0, session.system().state().allObjects().size());
	}

	// claim 2.2.1
	@Test
	public void aWordThatIsNoIntegerIsRefusedNamingTheKey() throws Exception {
		assertBothRefuse(ONE_A + "A_s = Set{abc}\n", "A_s", "abc");
	}

	// claim 2.2.2
	@Test
	public void aNestedSetIsRefusedNamingTheKey() throws Exception {
		assertBothRefuse(ONE_A + "A_s = Set{Set{1}}\n", "A_s", "Set{1}");
	}

	// claim 2.2.3
	@Test
	public void anObjectInTwoClassesOfOneHierarchyIsRefusedNamingObjectAndClasses() throws Exception {
		open(SPEC);
		String path = file("dup.properties",
				"[default]\nA_min = 1\nA_max = 2\nA = Set{o1}\nB_min = 1\nB_max = 1\nB = Set{o1}\no1_s = Set{2}\n");
		String vc = configCheck(path);
		assertFalse(vc, vc.contains("Config default is valid."));
		assertTrue(vc, errorNamingWord(vc, "o1", "A", "B"));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertTrue(output, errorNamingWord(output, "o1", "A", "B"));
		assertFalse(output, hasVerdict(output));
	}

	// claim 2.2.4, must keep working
	@Test
	public void aFileWithIntegerValuesIsValidAndSearched() throws Exception {
		open(SPEC);
		String path = file("ok.properties", ONE_A + "A_s = Set{2}\n");
		String vc = configCheck(path);
		assertTrue(vc, vc.contains("Config default is valid."));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, output.contains("INFO SATISFIABLE"));
		assertFalse(output, output.contains("UNSATISFIABLE"));
		assertTrue(useCheckPasses());
	}

	// claim 2.2.5, must keep working
	@Test
	public void anIntegerRangeIsNotRefused() throws Exception {
		open(SPEC);
		String path = file("range.properties", ONE_A + "Integer_min = -3\nInteger_max = 3\nA_s = Set{2}\n");
		String vc = configCheck(path);
		assertFalse(vc, vc.contains("ERROR"));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, output.contains("INFO SATISFIABLE"));
		assertFalse(output, output.contains("UNSATISFIABLE"));
	}
}
