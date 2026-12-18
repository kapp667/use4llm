package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;

/** Claims H1 to H7 and H11 on the committed files and on edited copies of them. */
class CoverageTest {
	private static final String COVERAGE = Env.resource("coverage.tsv");
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));

	private static Set<String> claimIds() throws IOException {
		Set<String> ids = new LinkedHashSet<>();
		for (String file : List.of("claims-a.tsv", "claims-b.tsv")) {
			Files.readAllLines(Env.handover().resolve(file)).stream().skip(1).map(l -> l.split("\t", 2)[0]).forEach(ids::add);
		}
		ids.add("n-1");
		ids.add("n-2");
		return ids;
	}

	/** The plan's table "Units in build order": claim id to unit. */
	private static Map<String, String> planUnits() throws IOException {
		Map<String, String> units = new LinkedHashMap<>();
		Pattern claim = Pattern.compile("[abn]-[0-9]+");
		for (String line : Files.readAllLines(Env.planFile())) {
			if (line.matches("\\| U[0-9]+ \\|.*")) {
				String[] cells = line.split("\\|");
				Matcher m = claim.matcher(cells[4]);
				while (m.find()) {
					units.put(m.group(), cells[1].trim());
				}
			}
		}
		return units;
	}

	@Test
	void H1_theCommittedTableHasThe76ClaimsAndTheUnitsOfThePlan() throws IOException {
		List<CoverageRow> rows = ClaimParser.parse(COVERAGE);
		assertEquals(76, rows.size());
		assertEquals(claimIds(), rows.stream().map(r -> r.id().value()).collect(Collectors.toSet()));
		assertEquals(List.of(), CoverageCheck.problems(rows, claimIds(), CLOSED));
		Map<String, String> plan = planUnits();
		assertEquals(76, plan.size(), "the plan's table names 76 claims");
		for (CoverageRow row : rows) {
			assertEquals(plan.get(row.id().value()), "U" + row.unit().n(), "unit of " + row.id().value());
		}
	}

	@Test
	void H2_seventyTwoRowsAreLiveAndFourArePending() {
		List<CoverageRow> rows = ClaimParser.parse(COVERAGE);
		Set<String> live = rows.stream().filter(r -> CoverageCheck.isLive(r, CLOSED)).map(r -> r.id().value()).collect(Collectors.toSet());
		assertEquals(Set.of("a-17", "b-7", "b-3", "b-4", "b-5", "b-12", "b-13", "b-14", "b-15", "b-16", "b-29", "b-33", "b-34", "b-36", "b-21", "b-22", "b-23", "b-30", "b-32", "b-19", "b-20", "b-38", "b-39", "b-43", "b-44", "b-45", "b-46", "b-48", "b-17", "b-18", "b-24", "b-47", "b-50", "b-51", "b-52", "b-53", "b-54", "b-55", "b-57", "b-58", "a-14", "b-41", "n-2", "b-8", "b-9", "b-11", "b-60", "b-62", "a-1", "a-2", "a-3", "a-4", "a-5", "a-6", "a-7", "a-8", "a-21", "a-22", "a-23", "b-1", "b-2", "n-1", "a-9", "a-10", "a-11", "a-12", "a-13", "a-15", "a-16", "a-18", "a-19", "a-20"), live);
		assertEquals(4, rows.size() - live.size());
		for (CoverageRow row : rows) {
			if (live.contains(row.id().value())) {
				assertTrue(row.mutation().isPresent(), row.id().value());
			}
		}
		assertEquals(new ClaimPredicate.Refused(org.tzi.use.tla.api.RefusalCode.NO_MODEL, "-"),
				rows.stream().filter(r -> r.id().value().equals("a-17")).findFirst().orElseThrow().predicate());
		assertEquals(new ClaimPredicate.Removed(org.tzi.use.tla.api.RefusalCode.REAL_TYPE, "C::r"),
				rows.stream().filter(r -> r.id().value().equals("a-21")).findFirst().orElseThrow().predicate());
		assertEquals(new ClaimPredicate.Refused(org.tzi.use.tla.api.RefusalCode.CONSTANTS_UNSET, "ConstProbe"),
				rows.stream().filter(r -> r.id().value().equals("b-7")).findFirst().orElseThrow().predicate());
	}

	@Test
	void H3_aChangedIdNamesTheMissingAndTheUnknownClaim() throws IOException {
		var rows = ClaimParser.parse(COVERAGE.replace("\nb-7\t", "\nb-99\t"));
		var problems = String.join("\n", CoverageCheck.problems(rows, claimIds(), CLOSED));
		assertTrue(problems.contains("b-7") && problems.contains("b-99"), problems);
	}

	@Test
	void H4_aDuplicatedIdIsNamed() throws IOException {
		String duplicated = COVERAGE.replace("\nb-3\t", "\nb-2\t");
		var problems = String.join("\n", CoverageCheck.problems(ClaimParser.parse(duplicated), claimIds(), CLOSED));
		assertTrue(problems.contains("duplicate id b-2"), problems);
	}

	@Test
	void H5_aLiveRowWithNoMutationIsNamed() throws IOException {
		String edited = COVERAGE.replace("\tDisableConstantsUnset\t", "\t-\t");
		var problems = CoverageCheck.problems(ClaimParser.parse(edited), claimIds(), CLOSED);
		assertTrue(problems.stream().anyMatch(p -> p.contains("b-7")), problems.toString());
		assertFalse(problems.stream().anyMatch(p -> p.contains("a-17")), problems.toString());
	}

	@Test
	void H6_anUntypedPredicateFailsTheParserNamingTheRow() {
		for (String bad : List.of("Refused(NO_SUCH_CODE, x)", "Foo(3)", "DistinctStatesEqual(many)", "Refused(NO_MODEL)", "Removed(NO_MODEL)", "Removed(NO_SUCH_CODE, x)", "VerdictEquals(1)")) {
			String edited = COVERAGE.replace("\tVerdictEquals\t", "\t" + bad + "\t");
			ClaimFormatException e = assertThrows(ClaimFormatException.class, () -> ClaimParser.parse(edited), bad);
			assertTrue(e.getMessage().contains("a-1"), e.getMessage());
		}
	}

	@Test
	void H6_everyVariantOfThePredicateParses() {
		assertEquals(new ClaimPredicate.DistinctStatesEqual(9), ClaimParser.parsePredicate("b-1", "DistinctStatesEqual(9)"));
		assertEquals(new ClaimPredicate.TraceLengthEqual(4), ClaimParser.parsePredicate("b-9", "TraceLengthEqual(4)"));
		assertEquals(new ClaimPredicate.ValuesPerStateEqual("enabled"), ClaimParser.parsePredicate("b-60", "ValuesPerStateEqual(enabled)"));
		assertEquals(new ClaimPredicate.InitialStateEqual(), ClaimParser.parsePredicate("b-33", "InitialStateEqual"));
	}

	@Test
	void H7_closingU13WhileB25HasNoMutationFails() throws IOException {
		Set<UnitId> closed = new LinkedHashSet<>(CLOSED);
		closed.add(new UnitId(13));
		var problems = CoverageCheck.problems(ClaimParser.parse(COVERAGE), claimIds(), closed);
		assertTrue(problems.contains("live row b-25 has no mutation"), problems.toString());
	}

	@Test
	void H11_theTwoNewClaimsHaveTheirUnitsAndPredicatesAndBothAreLive() {
		var rows = ClaimParser.parse(COVERAGE);
		CoverageRow n1 = rows.stream().filter(r -> r.id().value().equals("n-1")).findFirst().orElseThrow();
		CoverageRow n2 = rows.stream().filter(r -> r.id().value().equals("n-2")).findFirst().orElseThrow();
		assertEquals(new UnitId(11), n1.unit());
		assertEquals(new UnitId(7), n2.unit());
		assertEquals(new ClaimPredicate.ReachableValuesEqual("div-mod table"), n1.predicate());
		assertEquals(new ClaimPredicate.ReachableValuesEqual("full state with pc"), n2.predicate());
		assertTrue(CoverageCheck.isLive(n1, CLOSED));
		assertTrue(CoverageCheck.isLive(n2, CLOSED));
	}
}
