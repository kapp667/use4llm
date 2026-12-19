package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.ModuleName;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Site;

/** Plans what TLC checks and names every element. The plan holds every refusal that the whole-model rules found. */
final class CheckPlanner {
	private CheckPlanner() {
	}

	static Outcome<Program> plan(LoweredModel in, Set<RefusalCode> disabled) {
		Ir.Model m = in.model();
		if (m.state().pools().isEmpty()) {
			throw new PluginError("a model without a pooled class lands in U3");
		}
		List<Refusal> refusals = new ArrayList<>();
		if (ModuleName.of(m.useName()) instanceof Refused<ModuleName> r) {
			refusals.addAll(r.refusals().toList());
		}
		ModelAnalysis.check(in).stream().filter(r -> !disabled.contains(r.code())).forEach(refusals::add);
		Names.Result named = Names.of(m);
		refusals.addAll(named.refusals());
		if (!refusals.isEmpty()) {
			return refused(refusals);
		}
		Program program = new Program(new CheckedModel(m, named.names()), plan(in), Prelude.STANDARD, in.slice());
		if (emitChecked(program) instanceof Refused<GeneratedSpec> clash) {
			return new Refused<>(clash.refusals());
		}
		return new Ok<>(program);
	}

	private static CheckPlan plan(LoweredModel in) {
		java.util.Map<org.tzi.use.tla.api.OpRef, org.tzi.use.tla.api.Fairness> fairness = new java.util.LinkedHashMap<>();
		List<PropertyCheck> properties = new ArrayList<>();
		in.settings().properties().forEach(p -> properties.add(new PropertyCheck.Temporal(p)));
		for (Ir.Action a : in.model().actions()) {
			if (a instanceof Ir.CallRecords r && in.settings().ops().get(r.op()) instanceof org.tzi.use.tla.api.ConcurrentCalls cc
					&& cc.fair() != org.tzi.use.tla.api.Fairness.NONE) {
				fairness.put(r.op(), cc.fair());
			}
			if (a instanceof Ir.Processes p && in.settings().ops().get(p.op()) instanceof org.tzi.use.tla.api.ProcessBody pb
					&& pb.fair() != org.tzi.use.tla.api.Fairness.NONE) {
				fairness.put(p.op(), pb.fair());
			}
			if (a instanceof Ir.CallStep c && in.settings().ops().get(c.op()) instanceof org.tzi.use.tla.api.SettingsStep s) {
				if (s.fair() != org.tzi.use.tla.api.Fairness.NONE) {
					fairness.put(c.op(), s.fair());
				}
				if (s.angle()) {
					properties.add(new PropertyCheck.Angle(c.op()));
				}
			}
		}
		in.model().refinement().ifPresent(r -> properties.add(new PropertyCheck.Refines()));
		return new CheckPlan(fairness, safety(in), properties);
	}

	/** The given value of checkDeadlock, or, when absent, false for a model whose steps are all settings steps. */
	private static Safety safety(LoweredModel in) {
		Ir.Model m = in.model();
		List<Safety.InvariantRef> invariants = new ArrayList<>();
		m.invariants().forEach(i -> invariants.add(new Safety.InvariantRef(i.name())));
		for (Ir.AssocVar a : m.state().assocs()) {
			for (Ir.End end : List.of(a.first(), a.second())) {
				if (Names.bounded(end)) {
					invariants.add(new Safety.InvariantRef(Names.mult(a.name(), end.role())));
				}
			}
		}
		boolean onlySettingsSteps = m.actions().stream().allMatch(a -> a instanceof Ir.CreateStep || a instanceof Ir.CallStep);
		return new Safety(invariants, in.settings().model().checkDeadlock().orElse(!onlySettingsSteps));
	}

	/** The emitted spec, or NAME_CLASH when the emitter makes a fresh name that a model name already takes. */
	private static Outcome<GeneratedSpec> emitChecked(Program program) {
		try {
			return new Ok<>(Emitter.emit(program));
		} catch (Emitter.Clash clash) {
			return new Refused<>(new NonEmptyList<>(Refusal.of(RefusalCode.NAME_CLASH, Site.of(clash.ident()),
					clash.ident() + " is the name of a value that a body makes, and of " + clash.other()), List.of()));
		}
	}

	private static Outcome<Program> refused(List<Refusal> all) {
		return new Refused<>(new NonEmptyList<>(all.get(0), all.subList(1, all.size())));
	}

	static GeneratedSpec emit(Program program) {
		return Emitter.emit(program);
	}
}
