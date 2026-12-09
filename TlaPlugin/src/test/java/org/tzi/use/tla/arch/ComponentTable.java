package org.tzi.use.tla.arch;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.tzi.use.tla.support.Env;

/** Reads components.tsv and turns a row into the predicate of the classes it may depend on. */
final class ComponentTable {
	private ComponentTable() {
	}

	static List<ComponentRow> load() {
		return parse(Env.resource("components.tsv"));
	}

	/** Throws IllegalArgumentException on a malformed row. */
	static List<ComponentRow> parse(String tsv) {
		List<String> lines = tsv.lines().toList();
		if (lines.isEmpty() || !lines.get(0).equals("component\tpackage\tports_used\tmay_use")) {
			throw new IllegalArgumentException("components.tsv needs the header component, package, ports_used, may_use");
		}
		List<ComponentRow> rows = new ArrayList<>();
		for (String line : lines.subList(1, lines.size())) {
			String[] cells = line.split("\t", -1);
			if (cells.length != 4 || cells[0].isBlank() || cells[1].isBlank()) {
				throw new IllegalArgumentException("malformed row: " + line);
			}
			rows.add(new ComponentRow(cells[0], cells[1], set(cells[2]), set(cells[3])));
		}
		return rows;
	}

	private static Set<String> set(String cell) {
		return cell.isBlank() ? Set.of() : new LinkedHashSet<>(Arrays.asList(cell.split(",")));
	}

	/** java.., api.., its own package, its ports and its may_use entries; an entry ending in .. is a package tree. */
	static DescribedPredicate<JavaClass> allowedFor(ComponentRow row) {
		return new DescribedPredicate<>("allowed for component " + row.name()) {
			@Override
			public boolean test(JavaClass c) {
				String name = c.getName();
				String pkg = c.getPackageName();
				if (inTree(pkg, "java") || inTree(pkg, "org.tzi.use.tla.api") || pkg.equals(row.pkg())) {
					return true;
				}
				for (String port : row.portsUsed()) {
					if (name.equals(port) || name.startsWith(port + "$")) {
						return true;
					}
				}
				for (String entry : row.mayUse()) {
					if (entry.endsWith("..") ? inTree(pkg, entry.substring(0, entry.length() - 2)) : name.equals(entry)) {
						return true;
					}
				}
				return false;
			}
		};
	}

	private static boolean inTree(String pkg, String root) {
		return pkg.equals(root) || pkg.startsWith(root + ".");
	}
}
