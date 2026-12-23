package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.At;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.ClassSettings;
import org.tzi.use.tla.api.ConcurrentCalls;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.FiniteDomain;
import org.tzi.use.tla.api.InvariantScope;
import org.tzi.use.tla.api.InvariantSettings;
import org.tzi.use.tla.api.ModelSettings;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.OpRole;
import org.tzi.use.tla.api.PoolSize;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.StateReduction;
import org.tzi.use.tla.api.TemporalProperty;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.type.MapType;

/** What the keys have requested so far, and the refusals raised on the way. The rows of SettingsTable write into it. */
final class SettingsDraft {
	/** The pool keys of one class. */
	static final class ClassDraft {
		Integer objects;
		boolean stepNew;
		boolean symmetry;
		Fairness fair;
		String fairValue;
	}

	/** The role keys of one operation. */
	static final class OpDraft {
		final MClass cls;
		final MOperation op;
		boolean step;
		boolean calls;
		int records;
		boolean reuse;
		Fairness fair;
		boolean angle;
		final Map<String, FiniteDomain> params = new LinkedHashMap<>();
		/** Map parameters that a param_ key named, which are already refused. */
		final Set<String> mapGiven = new HashSet<>();

		OpDraft(MClass cls, MOperation op) {
			this.cls = cls;
			this.op = op;
		}

		OpRef ref() {
			return new OpRef(new ClassRef(cls.name()), op.name());
		}

		String element() {
			return cls.name() + "::" + op.name();
		}
	}

	final MModel model;
	OpRef init;
	StateReduction reduction;
	Boolean checkDeadlock;
	final Map<BasicType, FiniteDomain> domains = new EnumMap<>(BasicType.class);
	final Map<BasicType, FiniteDomain> bounds = new EnumMap<>(BasicType.class);
	final Map<String, ClassDraft> classes = new LinkedHashMap<>();
	final Map<String, OpDraft> ops = new LinkedHashMap<>();
	final Map<String, InvariantSettings> invariants = new LinkedHashMap<>();
	final List<TemporalProperty> properties = new ArrayList<>();
	/** The annotations of other tools, as "@name on element". An association class is walked twice and listed once. */
	final Set<String> otherAnnotations = new LinkedHashSet<>();
	private final List<Refusal> refusals = new ArrayList<>();
	private Map<ClassRef, ClassSettings> builtClasses = Map.of();
	private Map<OpRef, OpRole> builtOps = Map.of();

	SettingsDraft(MModel model) {
		this.model = model;
	}

	void refuse(RefusalCode code, String element, Object... args) {
		refusals.add(Refusal.of(code, Site.of(element), args));
	}

	boolean refused() {
		return !refusals.isEmpty();
	}

	void operation(MClass cls, MOperation op) {
		ops.put(cls.name() + "::" + op.name(), new OpDraft(cls, op));
	}

	ClassDraft classDraft(Target target) {
		return classes.computeIfAbsent(target.element(), k -> new ClassDraft());
	}

	OpDraft opDraft(Target target) {
		return ops.get(target.element());
	}

	/** Checks what only the whole of a class or an operation can say, and returns every refusal. */
	List<Refusal> finish() {
		Map<ClassRef, ClassSettings> builtC = new LinkedHashMap<>();
		finishClasses(builtC);
		Map<OpRef, OpRole> builtO = new LinkedHashMap<>();
		for (OpDraft op : ops.values()) {
			finishOperation(op, builtO);
		}
		builtClasses = builtC;
		builtOps = builtO;
		return refusals;
	}

	private void finishClasses(Map<ClassRef, ClassSettings> built) {
		boolean anySymmetry = classes.values().stream().anyMatch(c -> c.symmetry && c.objects != null);
		for (Map.Entry<String, ClassDraft> entry : classes.entrySet()) {
			String name = entry.getKey();
			ClassDraft c = entry.getValue();
			if (c.fair != null || c.fairValue != null) {
				if (c.stepNew) {
					refuse(RefusalCode.FAIR_ON_CREATION, name);
				} else {
					refuse(RefusalCode.SETTING_WRONG_ELEMENT, name, "fair", "a class without step=\"new\"",
							"an operation, or a class with step=\"new\"");
				}
			}
			if (c.objects == null) {
				if (c.stepNew) {
					refuse(RefusalCode.SETTING_BAD_VALUE, name, "step", "new", "objects on the same class");
				}
				if (c.symmetry) {
					refuse(RefusalCode.SETTING_BAD_VALUE, name, "symmetry", "true", "a class with objects");
				}
				continue;
			}
			if (anySymmetry && !c.symmetry) {
				refuse(RefusalCode.SETTING_BAD_VALUE, name, "symmetry", "absent",
						"symmetry=\"true\" on every pooled class, as on the others");
			}
			built.put(new ClassRef(name), new ClassSettings(new PoolSize(c.objects), c.stepNew, c.symmetry));
		}
	}

	private void finishOperation(OpDraft op, Map<OpRef, OpRole> built) {
		String element = op.element();
		boolean hasStepRole = op.step || op.calls;
		if (op.op.isProcess()) {
			if (hasStepRole || op.fair != null) {
				String other = op.step ? "step=call" : op.calls ? "calls" : "fair";
				refuse(RefusalCode.SETTING_TWO_ROLES, element, "process", other);
				return;
			}
			built.put(op.ref(), new ProcessBody(processFairness(op.op.processFairness())));
		}
		if (op.step && op.calls) {
			refuse(RefusalCode.SETTING_TWO_ROLES, element, "step=call", "calls");
			return;
		}
		if (!hasStepRole) {
			rejectStepKeys(element, op.fair != null, op.angle, op.params.keySet());
			return;
		}
		for (var param : op.op.paramList()) {
			if (param.type() instanceof MapType) {
				if (!op.mapGiven.contains(param.name())) {
					refuse(RefusalCode.MAP_PARAMETER, element, param.name());
				}
				return;
			}
		}
		Fairness fair = op.fair == null ? Fairness.NONE : op.fair;
		if (op.step) {
			built.put(op.ref(), new SettingsStep(fair, op.angle, op.params));
			return;
		}
		if (op.angle) {
			refuse(RefusalCode.SETTING_WRONG_ELEMENT, element, "angle", "an operation with calls",
					"an operation with step=\"call\"");
		}
		built.put(op.ref(), new ConcurrentCalls(op.records, op.reuse, fair, op.params));
	}

	private void rejectStepKeys(String element, boolean fair, boolean angle, Iterable<String> params) {
		if (fair) {
			refuse(RefusalCode.SETTING_WRONG_ELEMENT, element, "fair", "an operation with no step role",
					"an operation with step=\"call\" or calls");
		}
		if (angle) {
			refuse(RefusalCode.SETTING_WRONG_ELEMENT, element, "angle", "an operation with no step role",
					"an operation with step=\"call\"");
		}
		for (String p : params) {
			refuse(RefusalCode.SETTING_WRONG_ELEMENT, element, "param_" + p, "an operation with no step role",
					"an operation with step=\"call\" or calls");
		}
	}

	private static Fairness processFairness(String text) {
		return switch (text) {
			case "weak" -> Fairness.WEAK;
			case "strong" -> Fairness.STRONG;
			default -> Fairness.NONE;
		};
	}

	Settings settings() {
		ModelSettings m = new ModelSettings(Optional.ofNullable(init), InvariantScope.EVERY_STATE, domains, bounds,
				Optional.ofNullable(reduction), Optional.ofNullable(checkDeadlock));
		return new Settings(m, builtClasses, builtOps, invariants, properties, List.copyOf(otherAnnotations));
	}

	void invariantAt(Target target, At at) {
		invariants.put(target.element(), new InvariantSettings(at));
	}
}
