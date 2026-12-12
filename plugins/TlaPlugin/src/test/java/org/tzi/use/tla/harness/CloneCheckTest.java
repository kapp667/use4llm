package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.support.Env;

/** Claims K1 to K3: the clone check of issue 244, item 1, on the generated module of each live claim that has a judge. */
class CloneCheckTest {
	private static String judge(String relative) {
		try {
			return Files.readString(Env.handover().resolve("judges/b").resolve(relative));
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static final Map<String, String> JUDGE_OF = Map.of("b-3", "u2/Judge.tla", "b-4", "u2/Judge.tla", "b-5", "u2/Judge.tla",
			"b-29", "s6/Judge.tla", "b-34", "u3a/JudgeHolds.tla");

	private static GeneratedSpec generatedFor(String claim) {
		return switch (claim) {
			case "b-3" -> ClaimModels.spec(ClaimModels.constProbe(3, 1, 2));
			case "b-4" -> ClaimModels.spec(ClaimModels.constProbe(4, 1, 2));
			case "b-5" -> ClaimModels.spec(ClaimModels.constProbe(0));
			case "b-29" -> ClaimModels.spec(ClaimModels.clock(3, true));
			case "b-34" -> ClaimModels.spec(ClaimModels.assertHolds());
			default -> throw new IllegalArgumentException(claim);
		};
	}

	@Test
	void K1_noGeneratedModuleSharesALongRunWithItsJudge() {
		JUDGE_OF.forEach((claim, file) -> {
			var found = CloneCheck.check(claim + ".tla", generatedFor(claim).main().tla(), file, judge(file));
			assertTrue(found.isEmpty(), found.map(CloneCheck.Finding::message).orElse(""));
		});
	}

	@Test
	void K2_aJudgeAgainstItselfFailsNamingTheTwoFilesAndTheRun() {
		String text = judge("u2/Judge.tla");
		var found = CloneCheck.check("copy.tla", text, "u2/Judge.tla", text).orElseThrow();
		assertEquals("copy.tla", found.generated());
		assertEquals("u2/Judge.tla", found.judge());
		assertTrue(found.run() >= found.limit() && found.message().contains("copy.tla") && found.message().contains("u2/Judge.tla")
				&& found.message().contains(String.valueOf(found.run())), found.message());
	}

	@Test
	void K2_theOperatorsOfAGeneratedModulePastedIntoAJudgeFail() {
		String generated = generatedFor("b-3").main().tla();
		String pasted = judge("u2/Judge.tla") + "\n" + generated;
		assertTrue(CloneCheck.check("gen.tla", generated, "pasted.tla", pasted).isPresent());
	}

	@Test
	void K3_aPlusCalAlgorithmInACommentIsTokenizedNotStripped() {
		List<String> tokens = CloneCheck.tokens(judge("u3a/JudgeHolds.tla"));
		assertTrue(tokens.size() > 30, "a comment-stripping tokenizer sees 16 tokens, got " + tokens.size());
		assertTrue(tokens.contains("while") && tokens.contains("assert"), tokens.toString());
	}

	@Test
	void K3_anOrdinaryCommentIsStripped() {
		assertEquals(CloneCheck.tokens("x == 1"), CloneCheck.tokens("\\* a note\n(* a block\n   note *) x == 1"));
	}
}
