package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C3 and C5 to C10 of the U9 spec: the shapes that refines atomic does not support are refused with their code and
 * element, by the plan stage, and the model the plugin accepts keeps its spec. The shell prints the refusal, exits with 2 under
 * -q and leaves no file in out/. With the rule disabled the refusal is gone, and without the refines clause the same model is
 * accepted. C1, C2 and C4 are RefinesClaimsTest.
 */
class RefinesRefusalsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String REFINES = "refines atomic\n  map Counter::free = true\n";

	/** A process model of the locked counter whose Inc::run has this body, under the refines clause. counterOps are extra operations of Counter. */
	private static String processModel(String name, String counterOps, String body, String refines) {
		return String.join("\n", "@tla(init=\"World::setup\", invariants=\"every-state\")", "model " + name, "",
				"@tla(objects=\"1\")", "class World", "operations", "  setup()", "  begin", "    declare c : Counter, p : Inc;", "    c := new Counter;",
				"    c.n := 0;", "    c.free := true;", "    p := new Inc;", "    p.c := c", "  end", "end", "",
				"@tla(objects=\"1\")", "class Counter", "attributes", "  n : Integer", "  free : Boolean", counterOps, "end", "",
				"@tla(objects=\"1\")", "class Inc", "attributes", "  c : Counter", "operations", "  process run()", "  begin", body, "  end", "end", "", refines);
	}

	private static final String ADD = "operations\n  add(k : Integer)\n  begin\n    label I1: self.n := self.n + k\n  end";

	private static String body(String... statements) {
		return "    " + String.join("\n    ", statements);
	}

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	/** The shell refuses the model with exactly this line, exit code 2 with -q, and leaves no file in out/. */
	private static void assertShellRefuses(Path model, String line) throws IOException {
		Path cwd = Env.tempDir("u9-refuse");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(2, UseShell.exitCode(Env.tempDir("u9-refuse-q"), model, "tla out"));
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.count(), run.transcript());
		}
	}

	/** The read stage accepts the model: the refusal of these claims comes from the plan. Returns the plan's refusals. */
	private static List<Refusal> planRefusals(String useText, Set<RefusalCode> disabled) {
		LoweredModel lowered = Out.ok(Steps.read(Models.compile(useText), new NoConstants(), disabled));
		Outcome<Program> planned = CoreTestPort.plan(lowered, disabled);
		return planned instanceof Refused<Program> refused ? refused.refusals().toList() : List.of();
	}

	private static Optional<Refusal> refusal(List<Refusal> refusals, RefusalCode code, String element) {
		return refusals.stream().filter(r -> r.code() == code && r.site().element().equals(element)).findFirst();
	}

	private static String withoutRefines(String text) {
		String stripped = text.replace(REFINES, "").replace("refines atomic\n  map C::n = 1\n", "");
		assertTrue(stripped.length() < text.length(), "the model has no refines clause to strip");
		return stripped;
	}

	/** A model that creates a class by a creation step next to a process: the plan refuses the creation step under refines atomic. */
	private static String creationModel() {
		return processModel("Create", "", body("label A: self.c.n := 1;", "label B: await self.c.n > 0;", "self.c.n := 2"), "")
				.replace("\n\n\n", "\n\n") + "@tla(objects=\"1\", step=\"new\")\nclass C\nattributes\n  m : Integer init: 0\nend\n\n" + REFINES;
	}

	@Test
	void C3_aSettingsStepUnderRefinesAtomicIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses(ChoiceJudges.modelFile("models/u9c-bump.use"),
				"Error: tla: REFINES_NON_PROCESS_STEP Counter::bump: the settings step Counter::bump under refines atomic "
						+ "(the atomic reading covers process steps only) is not supported.");
		assertClaimKillsItsMutant("b-11", "DisableRefinesNonProcessStep");
	}

	@Test
	void C5_aCreationStepUnderRefinesAtomicIsRefusedByThePlan() {
		String text = creationModel();
		Refusal refusal = refusal(planRefusals(text, Set.of()), RefusalCode.REFINES_NON_PROCESS_STEP, "C")
				.orElseThrow(() -> new AssertionError("no refusal of the creation step of C: " + planRefusals(text, Set.of())));
		assertTrue(refusal.message().contains("the creation step of class C under refines atomic"), refusal.message());
		assertTrue(refusal.message().endsWith("is not supported."), refusal.message());
		// Without the rule the creation step is planned, and without the refines clause the model is accepted.
		assertTrue(refusal(planRefusals(text, Set.of(RefusalCode.REFINES_NON_PROCESS_STEP)), RefusalCode.REFINES_NON_PROCESS_STEP, "C").isEmpty());
		assertEquals(List.of(), planRefusals(text.replace(REFINES, ""), Set.of()));
	}

	@Test
	void C6_aLabelledSettingsOperationWithCallRecordsUnderRefinesAtomicIsRefusedByThePlan() {
		String counterOps = "operations\n  @tla(calls=\"1\")\n  op()\n  begin\n    label O1: self.n := self.n + 1\n  end";
		String text = processModel("Rec", counterOps, body("label A: self.c.n := 1"), REFINES);
		Refusal refusal = refusal(planRefusals(text, Set.of()), RefusalCode.REFINES_NON_PROCESS_STEP, "Counter::op")
				.orElseThrow(() -> new AssertionError("no refusal of the step Counter::op: " + planRefusals(text, Set.of())));
		assertTrue(refusal.message().contains("the settings step Counter::op under refines atomic"), refusal.message());
		assertTrue(refusal(planRefusals(text, Set.of(RefusalCode.REFINES_NON_PROCESS_STEP)), RefusalCode.REFINES_NON_PROCESS_STEP, "Counter::op").isEmpty());
		assertEquals(List.of(), planRefusals(text.replace(REFINES, ""), Set.of()));
	}

	/** Each body that the atomic reading does not cover, with the operations it needs. Each is legal under no refines clause. */
	private static final Map<String, String[]> UNSTRAIGHT = Map.of(
			"a procedure call", new String[] {ADD, body("label A: self.c.add(1);", "label B: self.c.n := self.c.n + 1")},
			"either", new String[] {"", body("label A: either self.c.n := 1 | self.c.n := 2 end;", "label B: self.c.n := self.c.n + 1")},
			"with", new String[] {"", body("label A: with v in Set{1, 2} do self.c.n := v end;", "label B: self.c.n := self.c.n + 1")},
			"a goto other than to the next label", new String[] {"", body("label A: self.c.n := 1;", "goto C;", "label B: self.c.n := 2;", "label C: self.c.n := self.c.n + 1")},
			"an await after the first label", new String[] {"", body("label A: self.c.n := 1;", "label B: await self.c.n > 0;", "self.c.n := 2")});

	@Test
	void C7_aProcessBodyThatIsNotStraightIsRefusedByThePlanForEachShapeAndAStraightBodyIsAccepted() throws IOException {
		for (var shape : UNSTRAIGHT.entrySet()) {
			String text = processModel("Shape", shape.getValue()[0], shape.getValue()[1], REFINES);
			Refusal refusal = refusal(planRefusals(text, Set.of()), RefusalCode.UNKNOWN_STATEMENT, "Inc::run")
					.orElseThrow(() -> new AssertionError(shape.getKey() + " is not refused: " + planRefusals(text, Set.of())));
			assertTrue(refusal.message().contains("the atomic reading of Inc::run under refines atomic"), shape.getKey() + ": " + refusal.message());
			// With the rule disabled the body is planned, and without the refines clause the same body is accepted.
			assertTrue(refusal(planRefusals(text, Set.of(RefusalCode.UNKNOWN_STATEMENT)), RefusalCode.UNKNOWN_STATEMENT, "Inc::run").isEmpty(), shape.getKey());
			assertEquals(List.of(), planRefusals(withoutRefines(text), Set.of()), shape.getKey());
		}
		// A straight body, with an await in its first step and a goto to the next label, is accepted.
		String straight = processModel("Straight", "", body("label A: await self.c.n >= 0;", "self.c.n := 1;", "goto B;", "label B: self.c.n := self.c.n + 1"), REFINES);
		assertEquals(List.of(), planRefusals(straight, Set.of()));
		// The shell prints the refusal as the spec words it.
		Path model = Env.tempDir("u9-shape").resolve("Shape.use");
		Files.writeString(model, processModel("Shape", ADD, body("label A: self.c.add(1);", "label B: self.c.n := self.c.n + 1"), REFINES));
		assertShellRefuses(model, "Error: tla: UNKNOWN_STATEMENT Inc::run: the atomic reading of Inc::run under refines atomic "
				+ "(a procedure call, either, with, a goto other than to the next label, or an await after the first label) is not supported.");
	}

	@Test
	void C8_aMapOfALocalOfAProgramCounterOrOfAnAssociationEndIsRefusedByUsesCompilerBeforeThePluginRuns() {
		String locked = ClaimModels.handoverText("b/u9c-locked.use");
		String map = "map Counter::free = true";
		assertTrue(locked.contains(map));
		String local = assertThrows(AssertionError.class, () -> Models.compile(locked.replace(map, "map Inc::t = 1"))).getMessage();
		assertTrue(local.contains("`refines atomic' maps `Inc::t', which is not an attribute of `Inc'."), local);
		String counter = assertThrows(AssertionError.class, () -> Models.compile(locked.replace(map, "map Inc::pc = 1"))).getMessage();
		assertTrue(counter.contains("`refines atomic' maps `Inc::pc', which is not an attribute of `Inc'."), counter);
		String withEnd = locked.replace(map, "map Inc::owner = null") + "\nassociation Holds between\n  Inc[*] role holders\n  Counter[1] role owner\nend\n";
		String end = assertThrows(AssertionError.class, () -> Models.compile(withEnd)).getMessage();
		assertTrue(end.contains("`refines atomic' does not map links"), end);
		assertTrue(end.contains("`refines atomic' maps `Inc::owner', which is not an attribute of `Inc'."), end);
	}

	@Test
	void C9_theRefinesSettingOnTheModelIsStillUnsupported() {
		String text = "@tla(refines=\"atomic\")\nmodel M\nclass C\nattributes\n  n : Integer init: 0\nend\n";
		Outcome<LoweredModel> out = Steps.read(Models.compile(text), new NoConstants(), Set.of());
		Refusal refusal = refusal(Out.refusals(out), RefusalCode.SETTING_UNSUPPORTED, "M").orElseThrow(() -> new AssertionError(out.toString()));
		assertTrue(refusal.message().contains("refines"), refusal.message());
	}

	@Test
	void C10_aProcessModelWithNoRefinesClauseKeepsItsSpecWithNoAbsNoPropertyAndNoAtomicModule() throws IOException {
		String text = withoutRefines(ClaimModels.handoverText("b/u9c-locked.use"));
		LoweredModel lowered = ClaimModels.lowered(text, new NoConstants());
		GeneratedSpec spec = StepRun.emit(lowered, Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused the model"));
		assertTrue(spec.atomic().isEmpty(), "an atomic module");
		assertFalse(spec.main().tla().contains("Abs ==") || spec.main().tla().contains("Refines"), "a refinement in the main module");
		assertFalse(spec.cfg().contains("PROPERTY Refines"), spec.cfg());
		// The shell leaves the two files of a spec with no refinement, and TLC finds no error.
		Path model = Env.tempDir("u9-plain").resolve("Locked.use");
		Files.writeString(model, text);
		String check = "tla -check -tlc " + Env.tlcJar() + " out";
		Path cwd = Env.tempDir("u9-plain-run");
		var run = UseShell.run(cwd, Optional.of(model), false, check);
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		try (Stream<Path> files = Files.list(cwd.resolve("out"))) {
			assertEquals(List.of("Locked.cfg", "Locked.tla"), files.map(f -> f.getFileName().toString()).sorted().toList());
		}
		TlcVerdict verdict = StepRun.checked(lowered, Optional.empty());
		assertInstanceOf(NoError.class, verdict, verdict.toString());
		assertTrue(planRefusals(text, Set.of()).isEmpty());
	}
}
