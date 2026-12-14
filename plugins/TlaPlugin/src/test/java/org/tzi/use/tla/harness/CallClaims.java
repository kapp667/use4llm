package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 9 live claims of U5: labelled bodies and await. A claim runs the plugin's pipeline on a model of the spec and
 * compares TLC's verdict, and the projection of the reachable states, with the hand-written PlusCal judge. A mutant
 * is either an edit of the planned program (AwaitGuard), a disabled refusal, or an edit of the model text
 * (see {@link #text}). A stage that fails on a mutant is a claim that does not hold on it.
 */
public final class CallClaims implements Function<CoverageRow, LiveClaim> {
	private static final Pattern CELL = Pattern.compile(":> (-?\\d+|TRUE|FALSE|Undef)");
	private static final Pattern WORD = Pattern.compile("\"(\\w+)\"");
	private static final Pattern NUMBER = Pattern.compile("-?\\d+|Undef");

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> {
			try {
				return switch (id) {
					case "b-43" -> projects("u8-loop.use", mutant, "Buf", "n", "got", "puts", "started");
					case "b-44" -> projects("u8-if.use", mutant, "Buf", "n", "log", "puts");
					case "b-45" -> projects("u8-busy.use", mutant, "B", "busy");
					case "b-38" -> projects("i193-entry.use", mutant, "Counter", "n", "k");
					case "b-48" -> projects("u3b-goto-holds.use", mutant, "Counter", "n");
					case "b-20" -> invariantViolated("g1-racy.use", "total", mutant);
					case "b-19" -> locked(mutant);
					case "b-39" -> refused("refuse-while-await.use", RefusalCode.UNLABELLED_WHILE_AWAIT, "Buf::consume", mutant);
					case "b-46" -> refused("u8-block.use", RefusalCode.AWAIT_IN_NESTED_BLOCK, "Buf::blockwait", mutant);
					default -> throw new IllegalStateException("no scenario for " + id);
				};
			} catch (RuntimeException | AssertionError e) {
				if (mutant.isEmpty()) {
					throw e;
				}
				return false; // a stage refused or failed on the mutant: the claim does not hold on it
			}
		};
	}

	/** The text of a handover model, edited when the mutant is one of the text variants. */
	public static String text(String file, Optional<Mutation> mutant) {
		String text = ClaimModels.handoverText("b/" + file);
		if (mutant.isEmpty()) {
			return text;
		}
		Mutation m = mutant.get();
		if (m == org.tzi.use.tla.harness.mutations.GotoDropped.MUTATION) {
			return switch (file) {
				case "i193-entry.use" -> ClaimModels.edit("GotoDropped", text, "      self.k := self.k + 2;\n      goto Top\n", "      self.k := self.k + 2\n");
				case "u3b-goto-holds.use" -> ClaimModels.edit("GotoDropped", text, "    goto Fin;\n", "");
				default -> text;
			};
		}
		if (m == org.tzi.use.tla.harness.mutations.LabelsDropped.MUTATION) {
			return ClaimModels.edit("LabelsDropped", ClaimModels.edit("LabelsDropped", text, "    label debit:\n", ""), "    label credit:\n", "");
		}
		if (m == org.tzi.use.tla.harness.mutations.WeakFairnessDropped.MUTATION) {
			return ClaimModels.edit("WeakFairnessDropped", text, ", fair=\"weak\"", "");
		}
		return text;
	}

	public static LoweredModel lowered(String file, Optional<Mutation> mutant) {
		return ClaimModels.lowered(text(file, mutant), new NoConstants());
	}

	public static Optional<TlcVerdict> verdict(String file, Optional<Mutation> mutant) {
		return StepRun.verdict(lowered(file, mutant), mutant);
	}

	private static boolean projects(String file, Optional<Mutation> mutant, String cls, String... attrs) {
		Optional<TlcVerdict> verdict = verdict(file, mutant);
		return verdict.isPresent() && verdict.get() instanceof NoError ok
				&& project(ok, cls, attrs).equals(judge(file.replace(".use", ".txt")));
	}

	private static boolean invariantViolated(String file, String name, Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = verdict(file, mutant);
		return verdict.isPresent() && verdict.get() instanceof InvariantViolated v && v.name().equals(name);
	}

	private static boolean locked(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = verdict("g1-locked.use", mutant);
		return verdict.isPresent() && verdict.get() instanceof NoError ok && ok.distinct() == 156
				&& callers(ok).equals(judge("g1-locked.txt"));
	}

	private static boolean refused(String file, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		Outcome<LoweredModel> out = Steps.read(Models.compile(text(file, Optional.empty())), new NoConstants(), disabled);
		if (out instanceof Refused<LoweredModel> refused) {
			for (Refusal r : refused.refusals().toList()) {
				if (r.code() == code && r.site().element().equals(element)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The judge's projected states, one line each, as the PlusCal judge of the spec prints them (see resources/projections). */
	public static Set<String> judge(String name) {
		return new TreeSet<>(Env.resource("projections/" + name).lines().filter(l -> !l.isBlank()).toList());
	}

	/** P(attrs) of the spec: the tuples of the attributes of the one object, over the states where the object exists. */
	public static Set<String> project(NoError ok, String cls, String... attrs) {
		Set<String> rows = new TreeSet<>();
		for (State s : ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values()) {
			if (s.values().get(cls).equals("{}")) {
				continue;
			}
			List<String> row = new ArrayList<>();
			for (String attr : attrs) {
				row.add(first(s, cls + "_" + attr));
			}
			rows.add(String.join(" ", row));
		}
		return rows;
	}

	/** Q of claim C9: (a, b, holders, callers) with callers the sorted (pc, amount) of the records that are not idle. */
	public static Set<String> callers(NoError ok) {
		Set<String> rows = new TreeSet<>();
		for (State s : ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values()) {
			if (s.values().get("Bank").equals("{}")) {
				continue;
			}
			List<String> pcs = words(s.values().get("Bank_transfer_pc"));
			List<String> amounts = numbers(s.values().get("Bank_transfer_amount"));
			List<String> held = new ArrayList<>();
			for (int i = 0; i < pcs.size(); i++) {
				String pc = pcs.get(i).equals("Idle") ? "Entry" : pcs.get(i).substring(0, 1).toUpperCase() + pcs.get(i).substring(1);
				if (!pc.equals("Entry")) {
					held.add(pc + ":" + amounts.get(i));
				}
			}
			held.sort(null);
			rows.add(String.join(" ", first(s, "Bank_a"), first(s, "Bank_b"), first(s, "Bank_holders"), held.isEmpty() ? "none" : String.join(",", held)));
		}
		return rows;
	}

	private static String first(State s, String var) {
		Matcher m = CELL.matcher(s.values().get(var));
		if (!m.find()) {
			throw new AssertionError("no value in " + var + " = " + s.values().get(var));
		}
		return m.group(1);
	}

	private static List<String> words(String value) {
		return WORD.matcher(value).results().map(r -> r.group(1)).toList();
	}

	private static List<String> numbers(String value) {
		return Arrays.asList(NUMBER.matcher(value).results().map(r -> r.group()).toArray(String[]::new));
	}
}
