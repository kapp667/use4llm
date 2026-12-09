package org.tzi.use.tla.arch;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.tzi.use.tla.support.Env;

/**
 * The tables behind the effect, kind and entry rules. effects.tsv, kinds.tsv and entries.tsv are generated from the
 * self-model. effect-jdk.tsv is hand-kept, because the JDK is not a component boundary.
 */
final class EffectTables {
	private EffectTables() {
	}

	/** One effect of a component, and the one class that may use it, or "" for every class of the component. */
	record Effect(String component, String effect, String owner) {
	}

	/** One JDK (or USE utility) name that an effect allows. kind is package, class or member. */
	record JdkName(String effect, String kind, String name) {
	}

	/** One class that USE loads, with the interface it implements. shellCmd is "" for the main class. */
	record Entry(String className, String iface, String shellCmd, String label, String help) {
	}

	/** One kind of type that a package may declare. */
	record Kind(String pkg, String kind) {
	}

	static List<Effect> effects() {
		return rows("effects.tsv", "component\teffect\towner", 3, c -> new Effect(c[0], c[1], c[2]));
	}

	static List<JdkName> jdk() {
		return rows("effect-jdk.tsv", "effect\tkind\tname", 3, c -> new JdkName(c[0], c[1], c[2]));
	}

	static List<Entry> entries() {
		return rows("entries.tsv", "class\tinterface\tshellcmd\tlabel\thelp", 5, c -> new Entry(c[0], c[1], c[2], c[3], c[4]));
	}

	static List<Kind> kinds() {
		return rows("kinds.tsv", "package\tkind", 2, c -> new Kind(c[0], c[1]));
	}

	/** The effects of a component, without "none". */
	static Set<String> effectsOf(String component) {
		return effects().stream().filter(e -> e.component().equals(component)).map(Effect::effect).collect(Collectors.toSet());
	}

	/** The owner class of a component's effects, or "" when every class of the component may use them. */
	static String ownerOf(String component) {
		return effects().stream().filter(e -> e.component().equals(component)).map(Effect::owner).filter(o -> !o.isBlank()).findFirst()
				.orElse("");
	}

	static Set<String> kindsOf(String pkg) {
		return kinds().stream().filter(k -> k.pkg().equals(pkg)).map(Kind::kind).collect(Collectors.toSet());
	}

	private static <T> List<T> rows(String resource, String header, int width, Function<String[], T> make) {
		List<String> lines = Env.resource(resource).lines().toList();
		if (lines.isEmpty() || !lines.get(0).equals(header)) {
			throw new IllegalArgumentException(resource + " needs the header " + header.replace('\t', ','));
		}
		List<T> rows = new ArrayList<>();
		for (String line : lines.subList(1, lines.size())) {
			String[] cells = line.split("\t", -1);
			if (cells.length != width || cells[0].isBlank()) {
				throw new IllegalArgumentException("malformed row of " + resource + ": " + line);
			}
			rows.add(make.apply(cells));
		}
		return rows;
	}
}
