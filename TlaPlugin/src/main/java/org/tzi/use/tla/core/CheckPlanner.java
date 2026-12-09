package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InternalError;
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
			throw new InternalError("a model without a pooled class lands in U3");
		}
		List<Refusal> refusals = new ArrayList<>();
		if (ModuleName.of(m.useName()) instanceof Refused<ModuleName> r) {
			refusals.addAll(r.refusals().toList());
		}
		refusals.addAll(ModelAnalysis.check(in));
		Names.Result named = Names.of(m);
		refusals.addAll(named.refusals());
		if (!refusals.isEmpty()) {
			return refused(refusals);
		}
		Program program = new Program(new CheckedModel(m, named.names()), new CheckPlan(safety(in)), Prelude.STANDARD);
		try {
			Emitter.emit(program);
		} catch (Emitter.Clash clash) {
			return refused(List.of(Refusal.of(RefusalCode.NAME_CLASH, Site.of(clash.ident()),
					clash.ident() + " is the name of a value that a body makes, and of " + clash.other())));
		}
		return new Ok<>(program);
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

	private static Outcome<Program> refused(List<Refusal> all) {
		return new Refused<>(new NonEmptyList<>(all.get(0), all.subList(1, all.size())));
	}

	static GeneratedSpec emit(Program program) {
		return Emitter.emit(program);
	}
}
