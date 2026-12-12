package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.List;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.ConcurrentCalls;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.At;
import org.tzi.use.tla.api.ActionConstraint;
import org.tzi.use.tla.api.View;

/** The whole-model rules of U3: a setting that a later unit lowers, and a body shape that U3 does not emit. */
final class ModelAnalysis {
	private ModelAnalysis() {
	}

	static List<Refusal> check(LoweredModel in) {
		List<Refusal> out = new ArrayList<>();
		var settings = in.settings();
		String model = in.model().useName();
		settings.model().reduction().ifPresent(r -> {
			String name = r instanceof View ? "view" : r instanceof ActionConstraint ? "actionConstraint" : "stateConstraint";
			out.add(later(model, name));
		});
		settings.model().bounds().keySet().forEach(t -> out.add(later(model, "bound_" + typeName(t))));
		if (!settings.properties().isEmpty()) {
			out.add(later(model, "property"));
		}
		settings.classes().forEach((cls, cs) -> {
			if (cs.symmetry()) {
				out.add(later(cls.name(), "symmetry"));
			}
		});
		settings.ops().forEach((op, role) -> {
			if (role instanceof SettingsStep s) {
				if (s.fair() != Fairness.NONE) {
					out.add(later(op.toString(), "fair"));
				}
				if (s.angle()) {
					out.add(later(op.toString(), "angle"));
				}
				if (!s.params().isEmpty()) {
					out.add(later(op.toString(), "param"));
				}
			} else if (role instanceof ConcurrentCalls) {
				out.add(later(op.toString(), "calls"));
			} else if (role instanceof ProcessBody) {
				out.add(later(op.toString(), "process"));
			}
		});
		settings.invariants().forEach((inv, s) -> {
			if (s.at() == At.QUIESCENT) {
				out.add(later(inv, "at=quiescent"));
			}
		});
		for (Ir.Action a : in.model().actions()) {
			if (a instanceof Ir.CallStep c) {
				checkBody(c.op(), c.body(), out);
			}
		}
		in.model().init().ifPresent(i -> checkBody(i.op(), i.body(), out));
		return out;
	}

	private static void checkBody(OpRef op, Ir.Body body, List<Refusal> out) {
		if (body.steps().size() != 1 || body.steps().get(0).await().isPresent()) {
			out.add(later(op.toString(), "a body with more than one step or an await"));
		}
	}

	private static Refusal later(String element, String setting) {
		return Refusal.of(RefusalCode.UNKNOWN_MODEL_ELEMENT, Site.of(element), "setting '" + setting + "' of " + element);
	}

	private static String typeName(BasicType t) {
		return switch (t) {
			case INTEGER -> "Integer";
			case STRING -> "String";
			case BOOLEAN -> "Boolean";
		};
	}
}
