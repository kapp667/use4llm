package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The clone check of issue 244, item 1. A generated module must not share a long run of normalized tokens with the
 * hand-written judge of its claim. Tokens are TLA+ lexemes without comments. A comment that opens with
 * --algorithm or --fair algorithm is PlusCal and is tokenized. An identifier that is not a keyword is ID and a
 * number is NUM.
 */
public final class CloneCheck {
	private static final Set<String> KEYWORDS = Set.of("ASSUME", "ASSUMPTION", "AXIOM", "CASE", "CHOOSE", "CONSTANT",
			"CONSTANTS", "ELSE", "EXCEPT", "EXTENDS", "IF", "IN", "INSTANCE", "LET", "LOCAL", "MODULE", "OTHER", "SF_", "THEN",
			"THEOREM", "UNCHANGED", "VARIABLE", "VARIABLES", "WF_", "WITH", "DOMAIN", "SUBSET", "UNION", "ENABLED", "TRUE", "FALSE",
			"BOOLEAN", "STRING", "begin", "end", "while", "if", "else", "then", "process", "variable", "variables", "assert", "await",
			"algorithm", "procedure", "macro", "skip", "either", "or", "with", "goto", "print", "return", "call", "define", "fair");
	private static final Pattern LEXEME = Pattern.compile(
			"\"[^\"]*\"|\\\\[A-Za-z]+|/\\\\|\\\\/|\\|->|<<|>>|==|<=|>=|=>|:>|:=|\\.\\.|[0-9]+|[A-Za-z_][A-Za-z_0-9]*|\\S");

	/** A clone: the two files that share a run, and the run's length against the allowed limit. */
	public record Finding(String generated, String judge, int run, int limit) {
		public String message() {
			return "clone: " + generated + " and " + judge + " share a run of " + run + " tokens, the limit is below " + limit;
		}
	}

	private CloneCheck() {
	}

	public static List<String> tokens(String text) {
		String body = comments(text);
		List<String> out = new ArrayList<>();
		Matcher m = LEXEME.matcher(body);
		while (m.find()) {
			String lexeme = m.group();
			if (lexeme.startsWith("\"")) {
				out.add("STR");
			} else if (Character.isDigit(lexeme.charAt(0))) {
				out.add("NUM");
			} else if (Character.isLetter(lexeme.charAt(0)) || lexeme.charAt(0) == '_') {
				out.add(KEYWORDS.contains(lexeme) ? lexeme : "ID");
			} else {
				out.add(lexeme);
			}
		}
		return out;
	}

	/** Removes line comments and block comments, except that a block comment of PlusCal keeps its text. */
	private static String comments(String text) {
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			if (text.startsWith("\\*", i)) {
				while (i < text.length() && text.charAt(i) != '\n') {
					i++;
				}
			} else if (text.startsWith("(*", i)) {
				int end = text.indexOf("*)", i + 2);
				end = end < 0 ? text.length() : end;
				String inner = text.substring(i + 2, end);
				String trimmed = inner.stripLeading();
				if (trimmed.startsWith("--algorithm") || trimmed.startsWith("--fair algorithm")) {
					out.append(' ').append(inner.replace("--", " ")).append(' ');
				}
				i = Math.min(text.length(), end + 2);
			} else {
				out.append(text.charAt(i++));
			}
		}
		return out.toString();
	}

	public static int longestRun(List<String> a, List<String> b) {
		int best = 0;
		int[] prev = new int[b.size() + 1];
		for (int i = 1; i <= a.size(); i++) {
			int[] cur = new int[b.size() + 1];
			for (int j = 1; j <= b.size(); j++) {
				if (a.get(i - 1).equals(b.get(j - 1))) {
					cur[j] = prev[j - 1] + 1;
					best = Math.max(best, cur[j]);
				}
			}
			prev = cur;
		}
		return best;
	}

	/** Empty when the generated module is not a clone of the judge: its longest run is below min(30, half the judge's tokens). */
	public static java.util.Optional<Finding> check(String generatedName, String generated, String judgeName, String judge) {
		List<String> j = tokens(judge);
		int limit = Math.min(30, j.size() / 2);
		int run = longestRun(tokens(generated), j);
		return run >= limit ? java.util.Optional.of(new Finding(generatedName, judgeName, run, limit)) : java.util.Optional.empty();
	}
}
