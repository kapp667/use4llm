package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.model.Generated;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/** The compiled ports are the ports that the self-model declares, with the signatures of port-signatures.tsv. */
class ModelConformanceTest {
	private static final String HEADER = "port\tmethod\tkind\treturns\tparams";

	/** The rows of the table by port, in file order. */
	private static Map<String, Set<String>> tableRows(String table) {
		List<String> lines = table.lines().toList();
		assertEquals(HEADER, lines.get(0));
		Map<String, Set<String>> byPort = new LinkedHashMap<>();
		for (String line : lines.subList(1, lines.size())) {
			byPort.computeIfAbsent(line.substring(0, line.indexOf('\t')), k -> new TreeSet<>()).add(line);
		}
		return byPort;
	}

	/**
	 * One row per public method that the class has, own or inherited, except the methods of Object, in the format of the
	 * table; then one row "public field NAME" per public field and one row "public nested class NAME" per public member class.
	 */
	private static Set<String> compiledRows(String port) throws ClassNotFoundException {
		Set<String> rows = new TreeSet<>();
		Class<?> type = Class.forName(port);
		for (Method m : type.getMethods()) {
			if (m.getDeclaringClass() == Object.class || m.isSynthetic() || m.isBridge()) {
				continue;
			}
			String params = Arrays.stream(m.getGenericParameterTypes()).map(Type::getTypeName).collect(Collectors.joining(","));
			rows.add(String.join("\t", port, m.getName(), Modifier.isStatic(m.getModifiers()) ? "static" : "instance",
					m.getGenericReturnType().getTypeName(), params));
		}
		for (Field f : type.getFields()) {
			rows.add("public field " + f.getName());
		}
		for (Class<?> nested : type.getClasses()) {
			rows.add("public nested class " + nested.getName());
		}
		return rows;
	}

	/** Each row only the table has as "missing", each row only the compiled class has as "extra". */
	static List<String> differences(String table) throws ClassNotFoundException {
		List<String> report = new ArrayList<>();
		for (Map.Entry<String, Set<String>> entry : tableRows(table).entrySet()) {
			Set<String> compiled = compiledRows(entry.getKey());
			for (String row : entry.getValue()) {
				if (!compiled.contains(row)) {
					report.add("missing " + entry.getKey() + ": " + row);
				}
			}
			for (String row : compiled) {
				if (!entry.getValue().contains(row)) {
					report.add("extra " + entry.getKey() + ": " + row);
				}
			}
		}
		return report;
	}

	@Test
	void everyCompiledPortHasExactlyTheMethodsOfTheGeneratedSignatureTable() throws Exception {
		List<String> report = differences(Env.resource("port-signatures.tsv"));
		assertEquals(List.of(), report, () -> "compiled ports differ from port-signatures.tsv:\n" + String.join("\n", report));
	}

	@Test
	void theTableCoversThePortsAndMethodsOfTheSelfModel() {
		Map<String, Set<String>> rows = tableRows(Env.resource("port-signatures.tsv"));
		Run run = UseShell.run(Env.tempDir("ports"), Optional.of(Generated.modelDir().resolve("tla-plugin.use")), false, "!create p : Plugin",
				"!p.build()", "? Port.allInstances()->size()", "? Method.allInstances()->size()", "exit");
		int methods = rows.values().stream().mapToInt(Set::size).sum();
		assertEquals(List.of("-> " + rows.size() + " : Integer", "-> " + methods + " : Integer"),
				run.lines().stream().filter(l -> l.startsWith("-> ")).toList(), run.transcript());
	}

	@Test
	void everyPortOfTheComponentTableIsDeclaredInTheSignatureTable() {
		Set<String> ports = tableRows(Env.resource("port-signatures.tsv")).keySet();
		for (ComponentRow row : ComponentTable.load()) {
			for (String used : row.portsUsed()) {
				assertTrue(ports.contains(used), used + " is used by " + row.name() + " but is no port of port-signatures.tsv");
			}
		}
	}

	@Test
	void aSignatureChangedInTheTableIsReportedAsOneMissingAndOneExtraRow() throws Exception {
		String table = Env.resource("port-signatures.tsv").lines()
				.filter(l -> l.equals(HEADER) || l.startsWith("org.tzi.use.tla.store.SpecWriter\t")).collect(Collectors.joining("\n", "", "\n"));
		String changed = table.replace("\torg.tzi.use.tla.api.Outcome<java.util.List<java.nio.file.Path>>\tjava.lang.String,java.nio.file.Path\n",
				"\torg.tzi.use.tla.api.Outcome<java.util.List<java.nio.file.Path>>\tjava.nio.file.Path\n");
		assertTrue(!changed.equals(table), "the committed table has the clear row");
		List<String> report = differences(changed);
		assertEquals(2, report.size(), report::toString);
		assertTrue(report.get(0).startsWith("missing org.tzi.use.tla.store.SpecWriter: ") && report.get(0).endsWith("\tjava.nio.file.Path"), report.get(0));
		assertTrue(report.get(1).startsWith("extra org.tzi.use.tla.store.SpecWriter: ") && report.get(1).endsWith("\tjava.lang.String,java.nio.file.Path"), report.get(1));
	}

	@Test
	void aPublicMethodThatTheTableDoesNotListIsReportedAsExtraWithItsClassName() throws Exception {
		String port = PortWithExtraMethod.class.getName();
		String table = HEADER + "\n" + port + "\tlisted\tstatic\tjava.lang.String\tint\n";
		List<String> report = differences(table);
		assertEquals(1, report.size(), report::toString);
		assertEquals("extra " + port + ": " + port + "\tunlisted\tstatic\tvoid\tjava.util.List<java.lang.String>", report.get(0));
	}

	@Test
	void aRowForAMethodThatTheClassLacksIsReportedAsMissing() throws Exception {
		String port = PortWithExtraMethod.class.getName();
		String table = HEADER + "\n" + port + "\tlisted\tstatic\tjava.lang.String\tint\n" + port + "\tunlisted\tstatic\tvoid\tjava.util.List<java.lang.String>\n"
				+ port + "\tabsent\tinstance\tvoid\t\n";
		assertEquals(List.of("missing " + port + ": " + port + "\tabsent\tinstance\tvoid\t"), differences(table));
	}

	@Test
	void P12_theRealPortsAndTheirTableHaveNoExtraRow() throws Exception {
		assertEquals(List.of(), differences(Env.resource("port-signatures.tsv")));
	}

	@Test
	void P13_aFieldANestedClassAndAnInheritedMethodAreEachOneExtraRow() throws Exception {
		String port = org.tzi.use.tla.store.FixturePort.class.getName();
		String table = HEADER + "\n" + port + "\town\tstatic\tjava.lang.String\t\n";
		List<String> report = differences(table);
		assertEquals(3, report.size(), report::toString);
		assertTrue(report.stream().anyMatch(r -> r.equals("extra " + port + ": public field RAW")), report::toString);
		assertTrue(report.stream().anyMatch(r -> r.equals("extra " + port + ": public nested class " + port + "$Raw")), report::toString);
		assertTrue(report.stream().anyMatch(r -> r.startsWith("extra " + port + ": " + port + "\tleak\tstatic\t")), report::toString);
	}
}
