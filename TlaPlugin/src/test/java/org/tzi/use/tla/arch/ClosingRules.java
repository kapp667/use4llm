package org.tzi.use.tla.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.tzi.use.tla.support.Env;

/**
 * The rules that close the routes around the self-model's checks: R7a, R7b and R14 on effects, R8 on the public
 * classes, R10 on the entry points and R11 on the kinds of type. Each rule reads a table that the self-model generates,
 * except effect-jdk.tsv.
 */
final class ClosingRules {
	private static final String PLUGIN = "org.tzi.use.tla.";
	private static final String API = "org.tzi.use.tla.api.";

	private ClosingRules() {
	}

	/** The rules that read a table and apply to any set of classes: R7a, R7b, R14, R10 and R11, keyed by rule and subject. */
	static Map<String, ArchRule> all(List<ComponentRow> rows) {
		var map = new LinkedHashMap<String, ArchRule>();
		for (ComponentRow row : rows) {
			map.put("R7a " + row.name(), noJdkOutsideEffects(row));
			map.put("R7b " + row.name(), noMemberOutsideEffects(row));
			if (!EffectTables.ownerOf(row.name()).isEmpty()) {
				map.put("R14 " + row.name(), effectsOnlyInTheOwner(row));
			}
		}
		for (String iface : EffectTables.entries().stream().map(EffectTables.Entry::iface).distinct().toList()) {
			map.put("R10 " + iface, onlyTheRowsImplement(iface));
		}
		for (EffectTables.Entry entry : EffectTables.entries()) {
			map.put("R10 " + entry.className(), rowImplementsItsInterface(entry));
		}
		for (String pkg : EffectTables.kinds().stream().map(EffectTables.Kind::pkg).distinct().toList()) {
			map.put("R11 " + pkg, onlyTheKinds(pkg));
		}
		return map;
	}

	private static boolean isJdk(JavaClass c) {
		String p = c.getPackageName();
		return p.startsWith("java.") || p.startsWith("javax.") || p.startsWith("jdk.") || p.startsWith("sun.");
	}

	private static String dotted(JavaClass c) {
		return c.getName().replace('$', '.');
	}

	private static boolean names(EffectTables.JdkName row, JavaClass c) {
		return switch (row.kind()) {
			case "package" -> c.getPackageName().equals(row.name());
			case "class" -> dotted(c).equals(row.name()) || dotted(c).startsWith(row.name() + ".");
			default -> false;
		};
	}

	/** R7a: a JDK class that a row of "none" or of an effect of the component names, unless a class row of another effect names it. */
	private static DescribedPredicate<JavaClass> jdkOutsideEffects(ComponentRow row) {
		Set<String> own = EffectTables.effectsOf(row.name());
		List<EffectTables.JdkName> table = EffectTables.jdk();
		return new DescribedPredicate<>("a JDK class that no effect of " + row.name() + " allows") {
			@Override
			public boolean test(JavaClass c) {
				JavaClass base = c.getBaseComponentType();
				if (!isJdk(base)) {
					return false;
				}
				boolean allowed = table.stream().anyMatch(r -> (r.effect().equals("none") || own.contains(r.effect())) && names(r, base));
				boolean denied = table.stream()
						.anyMatch(r -> r.kind().equals("class") && !r.effect().equals("none") && !own.contains(r.effect()) && names(r, base));
				return !allowed || denied;
			}
		};
	}

	static ArchRule noJdkOutsideEffects(ComponentRow row) {
		return noClasses().that().resideInAPackage(row.pkg()).should().dependOnClassesThat(jdkOutsideEffects(row))
				.as("R7a " + row.name() + ": a class of the component depends only on JDK classes that its effects allow").allowEmptyShould(true);
	}

	private static String member(JavaAccess<?> access) {
		return access.getTarget().getOwner().getName().replace('$', '.') + "." + access.getTarget().getName();
	}

	/** R7b: a member that a row of an effect the component lacks names, "never" included. */
	static ArchRule noMemberOutsideEffects(ComponentRow row) {
		Set<String> own = EffectTables.effectsOf(row.name());
		List<EffectTables.JdkName> table = EffectTables.jdk();
		DescribedPredicate<JavaAccess<?>> forbidden = new DescribedPredicate<>("a member that no effect of " + row.name() + " allows") {
			@Override
			public boolean test(JavaAccess<?> access) {
				String m = member(access);
				return table.stream().anyMatch(r -> r.kind().equals("member") && !r.effect().equals("none") && !own.contains(r.effect())
						&& r.name().equals(m));
			}
		};
		return noClasses().that().resideInAPackage(row.pkg()).should().accessTargetWhere(forbidden)
				.as("R7b " + row.name() + ": a class of the component accesses only members that its effects allow").allowEmptyShould(true);
	}

	/** R14: in a component whose effects have an owner, only the owner and its nested classes use them. */
	static ArchRule effectsOnlyInTheOwner(ComponentRow row) {
		String owner = EffectTables.ownerOf(row.name());
		Set<String> own = EffectTables.effectsOf(row.name());
		List<EffectTables.JdkName> table = EffectTables.jdk();
		DescribedPredicate<JavaClass> notOwner = new DescribedPredicate<>("not " + owner) {
			@Override
			public boolean test(JavaClass c) {
				return !c.getName().equals(owner) && !c.getName().startsWith(owner + "$");
			}
		};
		DescribedPredicate<JavaClass> effectClass = new DescribedPredicate<>("a class of an effect of " + row.name()) {
			@Override
			public boolean test(JavaClass c) {
				return table.stream().anyMatch(r -> own.contains(r.effect()) && names(r, c.getBaseComponentType()));
			}
		};
		DescribedPredicate<JavaAccess<?>> effectMember = new DescribedPredicate<>("a member of an effect of " + row.name()) {
			@Override
			public boolean test(JavaAccess<?> access) {
				return table.stream().anyMatch(r -> r.kind().equals("member") && own.contains(r.effect()) && r.name().equals(member(access)));
			}
		};
		return noClasses().that().resideInAPackage(row.pkg()).and(notOwner).should().dependOnClassesThat(effectClass).orShould()
				.accessTargetWhere(effectMember).as("R14 " + row.name() + ": only " + owner + " uses the effects of the component")
				.allowEmptyShould(true);
	}

	/** R10: a class that implements the interface of a row is a row of that interface. */
	static ArchRule onlyTheRowsImplement(String iface) {
		String regex = EffectTables.entries().stream().filter(e -> e.iface().equals(iface)).map(e -> Pattern.quote(e.className()))
				.collect(Collectors.joining("|"));
		return classes().that().implement(iface).should().haveNameMatching(regex)
				.as("R10 " + iface + ": only the classes of entries.tsv implement it").allowEmptyShould(true);
	}

	/** R10: the class of a row implements the interface of the row. */
	static ArchRule rowImplementsItsInterface(EffectTables.Entry entry) {
		return classes().that().haveFullyQualifiedName(entry.className()).should().implement(entry.iface())
				.as("R10 " + entry.className() + " implements " + entry.iface()).allowEmptyShould(true);
	}

	private static boolean hasKind(Class<?> c, String kind) {
		return switch (kind) {
			case "record" -> c.isRecord();
			case "enum" -> c.isEnum() || (c.getSuperclass() != null && c.getSuperclass().isEnum());
			case "sealed interface" -> c.isInterface() && c.isSealed();
			case "exception" -> Throwable.class.isAssignableFrom(c);
			default -> false;
		};
	}

	/** R11: every class of the package is of a kind that kinds.tsv gives the package. */
	static ArchRule onlyTheKinds(String pkg) {
		Set<String> kinds = EffectTables.kindsOf(pkg);
		return classes().that().resideInAPackage(pkg).should(new ArchCondition<JavaClass>("be a " + String.join(", a ", kinds)) {
			@Override
			public void check(JavaClass c, ConditionEvents events) {
				Class<?> reflected = c.reflect();
				if (kinds.stream().noneMatch(k -> hasKind(reflected, k))) {
					events.add(SimpleConditionEvent.violated(c, "Class <" + c.getName() + "> is none of: " + String.join(", ", kinds)));
				}
			}
		}).as("R11 " + pkg + ": a class is of a kind that kinds.tsv gives the package").allowEmptyShould(true);
	}

	/** The roots of R8: the ports and the entry classes. */
	static Set<String> mainRoots() {
		Set<String> roots = new TreeSet<>();
		Env.resource("port-signatures.tsv").lines().skip(1).forEach(l -> roots.add(l.substring(0, l.indexOf('\t'))));
		EffectTables.entries().forEach(e -> roots.add(e.className()));
		return roots;
	}

	/** The allowed set of R8: the roots, then to a fixed point every plugin class outside api that a public signature names. */
	static Set<String> allowedPublicClasses(Collection<String> roots) {
		Set<String> seen = new TreeSet<>();
		Deque<Class<?>> todo = new ArrayDeque<>();
		roots.forEach(r -> todo.add(load(r)));
		while (!todo.isEmpty()) {
			Class<?> c = todo.pop();
			if (!seen.add(c.getName())) {
				continue;
			}
			for (Method m : c.getDeclaredMethods()) {
				if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
					collect(m.getGenericReturnType(), todo);
					for (Type t : m.getGenericParameterTypes()) {
						collect(t, todo);
					}
				}
			}
			for (Constructor<?> k : c.getDeclaredConstructors()) {
				if (Modifier.isPublic(k.getModifiers())) {
					for (Type t : k.getGenericParameterTypes()) {
						collect(t, todo);
					}
				}
			}
			for (Field f : c.getDeclaredFields()) {
				if (Modifier.isPublic(f.getModifiers())) {
					collect(f.getGenericType(), todo);
				}
			}
			if (c.isSealed()) {
				for (Class<?> sub : c.getPermittedSubclasses()) {
					todo.add(sub);
				}
			}
		}
		return seen;
	}

	private static Class<?> load(String name) {
		try {
			return Class.forName(name, false, ClosingRules.class.getClassLoader());
		} catch (ClassNotFoundException e) {
			throw new AssertionError("no class " + name, e);
		}
	}

	private static void collect(Type type, Deque<Class<?>> todo) {
		if (type instanceof Class<?> c) {
			Class<?> base = c.isArray() ? c.getComponentType() : c;
			if (base.getName().startsWith(PLUGIN) && !base.getName().startsWith(API)) {
				todo.add(base);
			}
		} else if (type instanceof ParameterizedType p) {
			collect(p.getRawType(), todo);
			for (Type a : p.getActualTypeArguments()) {
				collect(a, todo);
			}
		} else if (type instanceof GenericArrayType g) {
			collect(g.getGenericComponentType(), todo);
		} else if (type instanceof WildcardType w) {
			for (Type b : w.getUpperBounds()) {
				collect(b, todo);
			}
			for (Type b : w.getLowerBounds()) {
				collect(b, todo);
			}
		} else if (type instanceof TypeVariable<?> v) {
			for (Type b : v.getBounds()) {
				collect(b, todo);
			}
		}
	}

	/** R8: every public class of the plugin outside api is in the allowed set. */
	static ArchRule publicClassesAreAllowed(Set<String> allowed) {
		return classes().that().resideInAPackage("org.tzi.use.tla..").and().resideOutsideOfPackage("org.tzi.use.tla.api..").and().arePublic()
				.should(new ArchCondition<JavaClass>("be a port, an entry class or a class that their signatures name") {
					@Override
					public void check(JavaClass c, ConditionEvents events) {
						if (!allowed.contains(c.getName())) {
							events.add(SimpleConditionEvent.violated(c, "Class <" + c.getName() + "> is public, and no port or entry names it"));
						}
					}
				}).as("R8: a public class outside api is a port, an entry class or named by their signatures").allowEmptyShould(true);
	}

	/** One line per violation, "violation <rule>: <detail>", of each rule over the classes. Empty when every rule holds. */
	static List<String> violations(Map<String, ArchRule> rules, JavaClasses classes) {
		List<String> lines = new ArrayList<>();
		rules.forEach((name, rule) -> {
			EvaluationResult result = rule.evaluate(classes);
			if (result.hasViolation()) {
				result.getFailureReport().getDetails().forEach(d -> lines.add("violation " + name + ": " + d.replace('\n', ' ')));
			}
		});
		return lines;
	}
}
