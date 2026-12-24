package org.tzi.use.tla.model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.support.Env;

/**
 * Generates the plugin's structure from its self-model, TlaPlugin/model/tla-plugin.use.
 *
 * <p>Usage: SelfModelGenerator &lt;USE home&gt; &lt;model dir&gt; &lt;out dir&gt;. It runs generate.cmd of the model dir in
 * the USE shell and cuts the answer of each of the seven queries out of the transcript. Exit 0: the eight files are
 * written. Exit 1: nothing is written and one line "generate: reason" is on stderr. Exit 3: the model's own check
 * failed; the eight files are written and each failing invariant is named on stderr.
 */
public final class SelfModelGenerator {
	static final String COMPONENTS = "src/test/resources/components.tsv";
	static final String ARCH_RULES = "src/test/resources/arch-rules.tsv";
	static final String PORT_SIGNATURES = "src/test/resources/port-signatures.tsv";
	static final String EFFECTS = "src/test/resources/effects.tsv";
	static final String ENTRIES = "src/test/resources/entries.tsv";
	static final String PLUGIN_XML = "useplugin.xml";
	static final String REFUSAL_CODE = "src/main/java/org/tzi/use/tla/api/RefusalCode.java";
	static final String VERDICT_OUTCOME = "src/main/java/org/tzi/use/tla/api/VerdictOutcome.java";

	private static final String PROMPT = "generate.cmd> ";
	private static final Pattern CHECKED = Pattern.compile("^checked (\\d+) invariants in .*, (\\d+) failures?\\.$");
	private static final Pattern INVARIANT = Pattern.compile("^checking invariant \\(\\d+\\) `([^']+)': (.*)$");
	private static final Pattern CODE_NAME = Pattern.compile("[A-Z][A-Z0-9_]*");
	private static final Pattern OUTCOME_NAME = Pattern.compile("[a-z][a-z0-9_]*");

	/** The exit code and the lines for stderr. */
	public record Result(int exit, List<String> messages) {
	}

	private SelfModelGenerator() {
	}

	public static void main(String[] args) {
		if (args.length != 3) {
			System.err.println("generate: usage: SelfModelGenerator <USE home> <model dir> <out dir>");
			System.exit(1);
		}
		Result result = run(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
		result.messages().forEach(System.err::println);
		System.exit(result.exit());
	}

	public static Result run(Path useHome, Path modelDir, Path outDir) {
		String transcript;
		try {
			transcript = runUse(useHome, modelDir);
		} catch (IOException e) {
			return refuse("cannot run USE: " + e.getMessage());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return refuse("interrupted");
		}
		if (transcript.startsWith("\u0000")) {
			return refuse(transcript.substring(1));
		}
		List<String> lines = transcript.lines().toList();
		for (String line : lines) {
			if (line.startsWith("Error") || line.startsWith("[Error]") || line.contains("Exception")) {
				return refuse("USE reported: " + line);
			}
		}
		List<String> failing = new ArrayList<>();
		boolean checked = false;
		for (String line : lines) {
			Matcher inv = INVARIANT.matcher(line);
			if (inv.matches() && !inv.group(2).equals("OK.")) {
				failing.add(inv.group(1));
			}
			if (CHECKED.matcher(line).matches()) {
				checked = true;
			}
		}
		if (!checked) {
			return refuse("the check line is missing from the USE transcript");
		}
		List<String> answers = answers(transcript);
		if (answers.size() != 7) {
			return refuse("expected 7 query answers, found " + answers.size());
		}
		String refusalCode;
		String verdictOutcome;
		try {
			refusalCode = refusalCode(answers.get(3));
			verdictOutcome = verdictOutcome(answers.get(6));
		} catch (IllegalArgumentException e) {
			return refuse(e.getMessage());
		}
		try {
			write(outDir, COMPONENTS, answers.get(0));
			write(outDir, ARCH_RULES, answers.get(1));
			write(outDir, PORT_SIGNATURES, answers.get(2));
			write(outDir, REFUSAL_CODE, refusalCode);
			write(outDir, VERDICT_OUTCOME, verdictOutcome);
			write(outDir, EFFECTS, answers.get(4));
			write(outDir, ENTRIES, answers.get(5));
			write(outDir, PLUGIN_XML, pluginXml(answers.get(5)));
		} catch (IOException e) {
			return refuse("cannot write " + outDir + ": " + e.getMessage());
		}
		if (failing.isEmpty()) {
			return new Result(0, List.of());
		}
		return new Result(3, failing.stream().map(n -> "generate: model check failed: " + n).toList());
	}

	/** useplugin.xml from the entries table: the main class names the plugin, each shell command becomes a command. */
	static String pluginXml(String entries) {
		StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<?use version=\"3.1.0\"?>\n");
		List<String[]> rows = entries.lines().skip(1).map(l -> l.split("\t", -1)).toList();
		String name = rows.stream().filter(r -> r[2].isEmpty()).map(r -> r[3]).findFirst().orElseThrow();
		out.append("<plugin name=\"").append(xml(name)).append("\" version=\"0.1\" publisher=\"use4llm\">\n\t<commands>\n");
		for (String[] r : rows) {
			if (!r[2].isEmpty()) {
				out.append("\t\t<command class=\"").append(r[0]).append("\"\n\t\t\tid=\"").append(r[0]).append("\" shellcmd=\"").append(xml(r[2]))
						.append("\"\n\t\t\tlabel=\"").append(xml(r[3])).append("\" help=\"").append(xml(r[4])).append("\">\n\t\t</command>\n");
			}
		}
		return out.append("\t</commands>\n</plugin>\n").toString();
	}

	private static String xml(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	private static Result refuse(String reason) {
		return new Result(1, List.of("generate: " + reason));
	}

	/** The USE output of generate.cmd on the model, or NUL and a reason when USE failed. */
	private static String runUse(Path useHome, Path modelDir) throws IOException, InterruptedException {
		Path home = useHome.toAbsolutePath();
		ProcessBuilder pb = new ProcessBuilder(Env.java("-jar", home.resolve("lib/use-gui.jar").toString(), "-H=" + home,
				"-nogui", "-nr", modelDir.resolve("tla-plugin.use").toAbsolutePath().toString(),
				modelDir.resolve("generate.cmd").toAbsolutePath().toString()));
		pb.redirectErrorStream(true);
		Path capture = Files.createTempFile("generate", ".out");
		try {
			pb.redirectOutput(capture.toFile());
			Process p = pb.start();
			p.getOutputStream().close();
			if (!p.waitFor(120, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				return "\u0000USE did not end in 120 seconds";
			}
			if (p.exitValue() != 0) {
				return "\u0000USE exited with " + p.exitValue();
			}
			StringBuilder text = new StringBuilder();
			for (String line : Files.readAllLines(capture, StandardCharsets.UTF_8)) {
				if (!line.startsWith("Picked up")) {
					text.append(line).append('\n');
				}
			}
			return text.toString();
		} finally {
			Files.deleteIfExists(capture);
		}
	}

	/** The text of each query answer: after "-> '" up to the "' : String" that ends the line before the next prompt. */
	private static List<String> answers(String transcript) {
		List<String> answers = new ArrayList<>();
		String text = "\n" + transcript;
		List<Integer> starts = new ArrayList<>();
		for (int at = text.indexOf("\n" + PROMPT); at >= 0; at = text.indexOf("\n" + PROMPT, at + 1)) {
			starts.add(at + 1);
		}
		for (int i = 0; i < starts.size(); i++) {
			int end = i + 1 < starts.size() ? starts.get(i + 1) : text.length();
			String block = text.substring(starts.get(i), end);
			if (!block.startsWith(PROMPT + "? ")) {
				continue;
			}
			String body = block.substring(block.indexOf('\n') + 1);
			if (!body.startsWith("-> '") || !body.endsWith("' : String\n")) {
				return answers;
			}
			answers.add(body.substring(4, body.length() - "' : String\n".length()));
		}
		return answers;
	}

	private static String refusalCode(String answer) {
		String[] rows = answer.split("\n", -1);
		if (!rows[0].equals("name\ttemplate") || !rows[rows.length - 1].isEmpty()) {
			throw new IllegalArgumentException("the refusal table has no header or no final newline");
		}
		List<String> constants = new ArrayList<>();
		for (int i = 1; i < rows.length - 1; i++) {
			String[] cells = rows[i].split("\t", -1);
			if (cells.length != 2 || !CODE_NAME.matcher(cells[0]).matches()) {
				throw new IllegalArgumentException("refusal row has no name and one template: " + rows[i]);
			}
			if (cells[1].contains("\"") || cells[1].contains("\\")) {
				throw new IllegalArgumentException("template of " + cells[0] + " holds a quote or a backslash");
			}
			constants.add("\t" + cells[0] + "(\"" + cells[1] + "\")");
		}
		StringBuilder out = new StringBuilder();
		out.append("package org.tzi.use.tla.api;\n\n");
		out.append("/**\n");
		out.append(" * Generated from TlaPlugin/model/tla-plugin.use by SelfModelGenerator. Do not edit.\n");
		out.append(" * The codes that only the claim harness types take the template \"{} is not supported.\", until their unit\n");
		out.append(" * writes the text of its claim's construct cell.\n");
		out.append(" */\n");
		out.append("public enum RefusalCode {\n");
		out.append(String.join(",\n", constants)).append(";\n\n");
		out.append(String.join("\n",
				"\tprivate final String template;",
				"",
				"\tRefusalCode(String template) {",
				"\t\tthis.template = template;",
				"\t}",
				"",
				"\t/** The message with each {} replaced by the next argument. */",
				"\tpublic String format(Object... args) {",
				"\t\tStringBuilder out = new StringBuilder();",
				"\t\tint from = 0;",
				"\t\tint next = 0;",
				"\t\tint at;",
				"\t\twhile ((at = template.indexOf(\"{}\", from)) >= 0) {",
				"\t\t\tout.append(template, from, at);",
				"\t\t\tout.append(next < args.length ? String.valueOf(args[next]) : \"{}\");",
				"\t\t\tnext++;",
				"\t\t\tfrom = at + 2;",
				"\t\t}",
				"\t\tout.append(template.substring(from));",
				"\t\treturn out.toString();",
				"\t}",
				"}",
				""));
		return out.toString();
	}

	/**
	 * The enum of the outcome table: one constant per row, in status order, each with its json name and its -q status.
	 * The seventh query answers a table with the header "name", a tab and "status", and one row per outcome.
	 */
	private static String verdictOutcome(String answer) {
		String[] rows = answer.split("\n", -1);
		if (!rows[0].equals("name\tstatus") || !rows[rows.length - 1].isEmpty()) {
			throw new IllegalArgumentException("the outcome table has no header or no final newline");
		}
		List<String[]> outcomes = new ArrayList<>();
		for (int i = 1; i < rows.length - 1; i++) {
			String[] cells = rows[i].split("\t", -1);
			if (cells.length != 2 || !OUTCOME_NAME.matcher(cells[0]).matches() || !cells[1].matches("0|[1-9][0-9]*")) {
				throw new IllegalArgumentException("outcome row has no name and one status: " + rows[i]);
			}
			outcomes.add(cells);
		}
		outcomes.sort(java.util.Comparator.comparingInt(cells -> Integer.parseInt(cells[1])));
		List<String> constants = outcomes.stream()
				.map(cells -> "\t" + cells[0].toUpperCase(java.util.Locale.ROOT) + "(\"" + cells[0] + "\", " + cells[1] + ")").toList();
		return String.join("\n",
				"package org.tzi.use.tla.api;",
				"",
				"/**",
				" * Generated from TlaPlugin/model/tla-plugin.use by SelfModelGenerator. Do not edit.",
				" * The outcome of a run: its name in tla-verdict.json and its exit status under -q.",
				" */",
				"public enum VerdictOutcome {",
				String.join(",\n", constants) + ";",
				"",
				"\tprivate final String json;",
				"\tprivate final int status;",
				"",
				"\tVerdictOutcome(String json, int status) {",
				"\t\tthis.json = json;",
				"\t\tthis.status = status;",
				"\t}",
				"",
				"\t/** The name of the outcome in tla-verdict.json. */",
				"\tpublic String json() {",
				"\t\treturn json;",
				"\t}",
				"",
				"\t/** The exit status of use -q for this outcome. */",
				"\tpublic int status() {",
				"\t\treturn status;",
				"\t}",
				"}",
				"");
	}

	private static void write(Path outDir, String relative, String text) throws IOException {
		Path file = outDir.resolve(relative);
		Files.createDirectories(file.getParent());
		Files.write(file, text.getBytes(StandardCharsets.UTF_8));
	}
}
