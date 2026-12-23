package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MAssociationEnd;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MDataType;
import org.tzi.use.uml.mm.MElementAnnotation;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MModelElement;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.MPrePostCondition;
import org.tzi.use.uml.mm.commonbehavior.communications.MSignal;
import org.tzi.use.uml.ocl.type.EnumType;

/**
 * Turns the @tla annotations into typed settings. The meaning of each key is one row of {@link SettingsTable}; this
 * class only walks the elements of the model, hands each key to its row and assembles the draft. An annotation with
 * another name belongs to another tool. It is refused when its name is close to tla or when it holds a setting that the
 * plugin would accept on that element, also with one typing error in the key. It is listed otherwise, so that no setting
 * is lost without a message.
 */
final class SettingsParser {
	private static final String ANNOTATION = "tla";

	private SettingsParser() {
	}

	static Outcome<Settings> parse(Source source, Set<RefusalCode> disabled) {
		MModel model = source.model();
		SettingsDraft draft = new SettingsDraft(model);
		keys(draft, new Target(Target.Kind.MODEL, model.name(), null, null, null), model);
		List<MClass> classes = new ArrayList<>(model.classes());
		classes.sort(Comparator.comparing(MClass::name));
		for (MClass cls : classes) {
			keys(draft, new Target(Target.Kind.CLASS, cls.name(), cls, null, null), cls);
			for (MAttribute a : cls.attributes()) {
				keys(draft, new Target(Target.Kind.ATTRIBUTE, cls.name() + "::" + a.name(), cls, null, null), a);
			}
			List<MOperation> ops = new ArrayList<>(cls.operations());
			ops.sort(Comparator.comparing(MOperation::name));
			for (MOperation op : ops) {
				draft.operation(cls, op);
				Target.Kind kind = op.hasResultType() ? Target.Kind.QUERY : Target.Kind.OPERATION;
				keys(draft, new Target(kind, cls.name() + "::" + op.name(), cls, op, null), op);
				for (MPrePostCondition c : op.preConditions()) {
					keys(draft, new Target(Target.Kind.PRECONDITION, cls.name() + "::" + op.name() + "::" + c.name(), cls, op, null), c);
				}
				for (MPrePostCondition c : op.postConditions()) {
					keys(draft, new Target(Target.Kind.POSTCONDITION, cls.name() + "::" + op.name() + "::" + c.name(), cls, op, null), c);
				}
			}
		}
		List<MClassInvariant> invariants = new ArrayList<>(model.classInvariants());
		invariants.sort(Comparator.comparing(MClassInvariant::qualifiedName));
		for (MClassInvariant inv : invariants) {
			String element = inv.cls().name() + "::" + inv.name();
			MClass owner = model.getClass(inv.cls().name());
			keys(draft, new Target(Target.Kind.INVARIANT, element, owner, null, inv), inv);
		}
		for (MAssociation assoc : model.associations()) {
			keys(draft, new Target(Target.Kind.ASSOCIATION, assoc.name(), null, null, null), assoc);
			for (MAssociationEnd end : assoc.associationEnds()) {
				keys(draft, new Target(Target.Kind.ASSOCIATION_END, assoc.name() + "::" + end.nameAsRolename(), null, null, null), end);
			}
		}
		for (EnumType enumeration : model.enumTypes()) {
			keys(draft, new Target(Target.Kind.ENUMERATION, enumeration.name(), null, null, null), enumeration);
		}
		for (MDataType type : model.dataTypes()) {
			outside(draft, Target.Kind.DATA_TYPE, type.name(), type);
			type.attributes().forEach(a -> outside(draft, Target.Kind.DATA_TYPE, type.name() + "::" + a.name(), a));
			for (MOperation op : type.operations()) {
				String element = type.name() + "::" + op.name();
				outside(draft, Target.Kind.DATA_TYPE, element, op);
				op.preConditions().forEach(c -> outside(draft, Target.Kind.DATA_TYPE, element + "::" + c.name(), c));
				op.postConditions().forEach(c -> outside(draft, Target.Kind.DATA_TYPE, element + "::" + c.name(), c));
			}
		}
		model.getSignals().stream().sorted(Comparator.comparing(MSignal::name)).forEach(signal -> {
			outside(draft, Target.Kind.SIGNAL, signal.name(), signal);
			signal.getAttributes().stream().sorted(Comparator.comparing(MAttribute::name))
					.forEach(a -> outside(draft, Target.Kind.SIGNAL, signal.name() + "::" + a.name(), a));
		});
		List<Refusal> refusals = new ArrayList<>(draft.finish());
		refusals.removeIf(r -> disabled.contains(r.code()));
		if (!refusals.isEmpty()) {
			return new Refused<>(new NonEmptyList<>(refusals.get(0), refusals.subList(1, refusals.size())));
		}
		return new Ok<>(draft.settings());
	}

	/** An element that no key row accepts. */
	private static void outside(SettingsDraft draft, Target.Kind kind, String name, MModelElement element) {
		keys(draft, new Target(kind, name, null, null, null), element);
	}

	private static void keys(SettingsDraft draft, Target target, MModelElement element) {
		for (MElementAnnotation annotation : new TreeMap<>(element.getAllAnnotations()).values()) {
			String name = annotation.getName();
			Map<String, String> values = annotation.getValues();
			if (name.equals(ANNOTATION)) {
				if (values.isEmpty()) {
					draft.refuse(RefusalCode.SETTING_NOT_READ, target.element(), name, "holds no setting");
				}
				values.forEach((key, value) -> SettingsTable.apply(draft, target, key, value));
				continue;
			}
			SortedMap<String, String> known = new TreeMap<>();
			values.forEach((key, value) -> SettingsTable.known(draft.model, target, key, value).ifPresent(k -> known.put(key, k)));
			Optional<String> setting = known.keySet().stream().filter(k -> known.get(k).equals(k)).findFirst();
			if (name.toLowerCase(Locale.ROOT).startsWith(ANNOTATION) || SettingsTable.near(name, ANNOTATION)) {
				draft.refuse(RefusalCode.SETTING_NOT_READ, target.element(), name, "is close to '@tla', the one annotation that the plugin reads");
			} else if (setting.isPresent()) {
				draft.refuse(RefusalCode.SETTING_NOT_READ, target.element(), name, "holds the setting " + setting.get() + "=\""
						+ values.get(setting.get()) + "\", which the plugin reads in '@tla' only");
			} else if (!known.isEmpty()) {
				draft.refuse(RefusalCode.SETTING_NOT_READ, target.element(), name, "holds the key '" + known.firstKey() + "', which is close to '"
						+ known.get(known.firstKey()) + "', a setting that the plugin reads in '@tla' only");
			} else {
				draft.otherAnnotations.add("@" + name + " on " + target.element());
			}
		}
	}
}
