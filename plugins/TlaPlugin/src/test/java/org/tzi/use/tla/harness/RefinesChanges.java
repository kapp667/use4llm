package org.tzi.use.tla.harness;

import java.util.Optional;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Module;

/**
 * The broken variants of the U9 claims. Both edit the generated text by the shape that the spec gives: the refinement
 * instance of the main module is {@code Abs == INSTANCE <Model>Atomic WITH <substitutions>} and the atomic module defines
 * its step relation as {@code Next == ...}. An edit that leaves the text unchanged fails and names the mutation.
 */
public final class RefinesChanges {
	private RefinesChanges() {
	}

	/** The refinement map is dropped: the instance has no WITH clause, so every attribute of the atomic module is the concrete one. */
	public static SpecChange mapDropped() {
		return new SpecChange(spec -> new GeneratedSpec(
				new Module(spec.main().name(), edit("RefinementMapDropped", spec.main().tla(), "(?s)(\\nAbs == INSTANCE \\w+)\\s+WITH\\s.*?(?=\\n\\S)", "$1")),
				spec.atomic(), spec.cfg(), spec.actions()));
	}

	/** The atomic module allows every change: Next is TRUE, so Spec == [][TRUE]_vars holds of every behavior. */
	public static SpecChange atomicAnyChange() {
		return new SpecChange(spec -> {
			Module atomic = spec.atomic().orElseThrow(() -> new IllegalStateException("mutation AtomicAnyChange: the spec has no atomic module"));
			return new GeneratedSpec(spec.main(),
					Optional.of(new Module(atomic.name(), edit("AtomicAnyChange", atomic.tla(), "(?s)\\nNext ==.*?(?=\\n\\S)", "\nNext == TRUE"))), spec.cfg(), spec.actions());
		});
	}

	/** The map of the main module reads nothing from the object: every mapped value is the constant TRUE. */
	public static SpecChange mapConstant() {
		return new SpecChange(spec -> new GeneratedSpec(
				new Module(spec.main().name(), edit("MapConstant", spec.main().tla(), "(IF self \\\\in \\w+ THEN )[^\\n]*?( ELSE \\w+\\[self\\]\\])", "$1TRUE$2")),
				spec.atomic(), spec.cfg(), spec.actions()));
	}

	private static String edit(String mutation, String text, String pattern, String replacement) {
		String edited = Pattern.compile(pattern).matcher(text).replaceAll(replacement);
		if (edited.equals(text)) {
			throw new IllegalStateException("mutation " + mutation + " leaves the spec unchanged: no text matches " + pattern);
		}
		return edited;
	}
}
