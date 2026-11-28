package org.tzi.kodkod.model.config.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.apache.commons.configuration.Configuration;
import org.tzi.kodkod.model.iface.IAttribute;
import org.tzi.kodkod.model.iface.IClass;
import org.tzi.kodkod.model.iface.IModel;
import org.tzi.kodkod.model.type.SetType;
import org.tzi.kodkod.model.type.Type;
import org.tzi.kodkod.model.type.TypeAtoms;
import org.tzi.kodkod.model.type.TypeConstants;
import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MAssociationClass;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MModel;

/**
 * The keys of a configuration section that name something of the model. These are the
 * forms {@link PropertyConfigurationVisitor} reads; any other key of a section is unknown
 * and must be reported, not ignored. A key of an attribute the model validator does not
 * translate is reported too, with the attribute it names: the visitor never reads it.
 * <p>
 * The names come from the USE model, not from the transformed model: the transformation
 * leaves out some attributes (for example of type OclAny) and stops at the first element it
 * cannot transform, and a key of such an element names something of the model all the same.
 */
public final class UnknownConfigurationKeys {

	private static final String[] GLOBAL_KEYS = { TypeConstants.INTEGER, TypeConstants.INTEGER + PropertyEntry.integerValuesMin,
			TypeConstants.INTEGER + PropertyEntry.integerValuesMax, TypeConstants.STRING,
			TypeConstants.STRING + PropertyEntry.stringValuesMin, TypeConstants.STRING + PropertyEntry.stringValuesMax,
			TypeConstants.REAL, TypeConstants.REAL + PropertyEntry.realValuesMin,
			TypeConstants.REAL + PropertyEntry.realValuesMax, TypeConstants.REAL + PropertyEntry.realStep,
			PropertyEntry.aggregationcyclefreeness, PropertyEntry.forbiddensharing };

	private UnknownConfigurationKeys() {
	}

	/**
	 * The error lines for the keys of the section that cannot take effect: a key that names nothing of the
	 * model, and a key of an attribute that the translated model does not hold. In the order the section
	 * gives the keys. The values of the section that the search cannot read follow them.
	 *
	 * @param model
	 *            the USE model
	 * @param translated
	 *            the model the model validator translated from the USE model
	 */
	public static List<String> refusals(MModel model, IModel translated, Configuration config) {
		Map<String, String> notTranslated = new HashMap<String, String>();
		Set<String> known = knownKeys(model, translated, config, notTranslated);
		List<String> refusals = new ArrayList<String>();
		for (Iterator<String> keys = config.getKeys(); keys.hasNext();) {
			String key = keys.next();
			if (!known.contains(key)) {
				String attribute = notTranslated.get(key);
				refusals.add(attribute == null ? unknownMessage(key) : notTranslatedMessage(key, attribute));
			}
		}
		refusals.addAll(valueRefusals(model, translated, config));
		return refusals;
	}

	private static String unknownMessage(String key) {
		return "ERROR: " + key + ": this key names no class, attribute, association, invariant or option of the model. "
				+ "The model validator does not search with this configuration.";
	}

	private static String notTranslatedMessage(String key, String attribute) {
		return "ERROR: " + key + ": " + attribute + ", which the model validator does not translate, so this setting has no effect. "
				+ "The model validator does not search with this configuration.";
	}

	/**
	 * The keys that name something translated. The keys of an attribute that is not translated go to
	 * {@code notTranslated}, with the attribute they name.
	 */
	private static Set<String> knownKeys(MModel model, IModel translated, Configuration config,
			Map<String, String> notTranslated) {
		Set<String> known = new HashSet<String>(Arrays.asList(GLOBAL_KEYS));
		for (MAssociation association : model.associations()) {
			String name = association.name();
			known.add(name);
			known.add(name + PropertyEntry.linksMin);
			known.add(name + PropertyEntry.linksMax);
		}
		for (MClass clazz : model.classes()) {
			String name = clazz.name();
			known.add(name);
			known.add(name + PropertyEntry.objMin);
			known.add(name + PropertyEntry.objMax);
			if (clazz instanceof MAssociationClass) {
				known.add(name + PropertyEntry.ASSOCIATIONCLASS);
			}
			IClass translatedClass = translated.getClass(name);
			List<String> objects = objects(clazz, config);
			for (MAttribute attribute : clazz.attributes()) {
				String prefix = name + "_" + attribute.name();
				List<String> keys = new ArrayList<String>(Arrays.asList(prefix, prefix + PropertyEntry.attributeDefValuesMin,
						prefix + PropertyEntry.attributeDefValuesMax, prefix + PropertyEntry.attributeColSizeMin,
						prefix + PropertyEntry.attributeColSizeMax));
				for (String object : objects) {
					keys.add(object + "_" + attribute.name());
				}
				if (translatedClass != null && translatedClass.getAttribute(attribute.name()) != null) {
					known.addAll(keys);
				} else {
					String reason = "attribute " + name + "::" + attribute.name() + " has type " + attribute.type().shortName();
					for (String key : keys) {
						notTranslated.put(key, reason);
					}
				}
			}
		}
		for (MClassInvariant invariant : model.classInvariants()) {
			known.add(invariant.qualifiedName().replaceFirst("::", "_"));
		}
		return known;
	}

	/**
	 * The objects listed for the class and its subclasses, as the visitor reads them.
	 */
	private static List<String> objects(MClass clazz, Configuration config) {
		List<String> objects = ownObjects(clazz, config);
		for (MClass child : clazz.children()) {
			objects.addAll(objects(child, config));
		}
		return objects;
	}

	/**
	 * The objects the class lists. An association class lists its objects under its name with the suffix _ac, and
	 * its plain name holds its links.
	 */
	private static List<String> ownObjects(MClass clazz, Configuration config) {
		List<String> objects = new ArrayList<String>();
		addObjects(clazz instanceof MAssociationClass ? clazz.name() + PropertyEntry.ASSOCIATIONCLASS : clazz.name(),
				config, objects);
		return objects;
	}

	/**
	 * The error lines for the values that the search cannot read: a value of an attribute that is no value of
	 * the attribute's type, and an object that is listed for more than one class. mv -vc and mv -validate both
	 * give them, so no file with such a value is called valid or searched.
	 */
	private static List<String> valueRefusals(MModel model, IModel translated, Configuration config) {
		List<String> refusals = new ArrayList<String>();
		for (MClass clazz : model.classes()) {
			IClass translatedClass = translated.getClass(clazz.name());
			if (translatedClass == null) {
				continue;
			}
			Set<String> objects = new LinkedHashSet<String>(objects(clazz, config));
			for (MAttribute attribute : clazz.attributes()) {
				IAttribute translatedAttribute = translatedClass.getAttribute(attribute.name());
				if (translatedAttribute == null) {
					continue;
				}
				Type type = translatedAttribute.type();
				String typeName = attribute.type().shortName();
				refusals.addAll(valueRefusals(clazz.name() + "_" + attribute.name(), type, typeName, true, config));
				for (String object : objects) {
					refusals.addAll(valueRefusals(object + "_" + attribute.name(), type, typeName, type.isCollection(), config));
				}
			}
		}
		refusals.addAll(sharedObjectRefusals(model, config));
		return refusals;
	}

	/**
	 * The error lines for the values that a key gives to an attribute of the given type. A class list, and the
	 * list of an object for a set attribute, is read as a set written Set{a,b,c}. The value of any other object is
	 * the whole text of its key. Undefined values are not checked.
	 */
	private static List<String> valueRefusals(String key, Type type, String typeName, boolean set, Configuration config) {
		List<String> refusals = new ArrayList<String>();
		if (!config.containsKey(key)) {
			return refusals;
		}
		List<String> values = new ArrayList<String>();
		if (set) {
			String text = String.join(",", config.getStringArray(key)).trim();
			if (text.equals(TypeConstants.UNDEFINED_SET)) {
				return refusals;
			}
			if (!text.startsWith("Set{") || !text.endsWith("}")) {
				return refusals; // the loader reports a list that is no Set{a,b,c}
			}
			values.addAll(Arrays.asList(text.substring(4, text.length() - 1).split(",", -1)));
		} else {
			values.add(config.getString(key, ""));
		}
		Type elemType = type.isCollection() ? ((SetType) type).elemType() : type;
		for (String value : values) {
			value = value.trim();
			if (value.equals(TypeConstants.UNDEFINED) || value.equals(TypeConstants.UNDEFINED_SET)) {
				continue;
			}
			if (!isValueOf(elemType, value)) {
				refusals.add("ERROR: " + key + ": " + (value.isEmpty() ? "an empty value" : value) + " is no value of "
						+ typeName + ". The model validator does not search with this configuration.");
			}
		}
		return refusals;
	}

	/**
	 * Whether the search reads the text as a value of the type: an integer or a real number for those types, a
	 * bare literal for an enumeration. A nested set is no value of a type other than String.
	 */
	private static boolean isValueOf(Type type, String value) {
		if (type.isString()) {
			return true;
		}
		if (value.isEmpty() || value.contains("{") || value.contains("}")) {
			return false;
		}
		try {
			if (type.isInteger()) {
				Integer.valueOf(value);
			} else if (type.isReal()) {
				Double.parseDouble(value);
			} else if (type.isEnum()) {
				return ((TypeAtoms) type).atoms().contains(((TypeAtoms) type).name() + "_" + value);
			}
		} catch (NumberFormatException e) {
			return false;
		}
		return true;
	}

	/**
	 * The error lines for an object that a class list gives to two classes of one inheritance hierarchy. An
	 * object is one instance, so a hierarchy gives it one class.
	 */
	private static List<String> sharedObjectRefusals(MModel model, Configuration config) {
		Map<String, String> parentOf = new HashMap<String, String>();
		for (MClass clazz : model.classes()) {
			for (MClass child : clazz.children()) {
				parentOf.put(child.name(), clazz.name());
			}
		}
		Map<String, Map<String, Set<String>>> classesOfObject = new TreeMap<String, Map<String, Set<String>>>();
		for (MClass clazz : model.classes()) {
			String hierarchy = rootOf(clazz.name(), parentOf);
			for (String object : ownObjects(clazz, config)) {
				Map<String, Set<String>> byHierarchy = classesOfObject.get(object);
				if (byHierarchy == null) {
					byHierarchy = new TreeMap<String, Set<String>>();
					classesOfObject.put(object, byHierarchy);
				}
				Set<String> classes = byHierarchy.get(hierarchy);
				if (classes == null) {
					classes = new TreeSet<String>();
					byHierarchy.put(hierarchy, classes);
				}
				classes.add(clazz.name());
			}
		}
		List<String> refusals = new ArrayList<String>();
		for (Map.Entry<String, Map<String, Set<String>>> entry : classesOfObject.entrySet()) {
			for (Set<String> classes : entry.getValue().values()) {
				if (classes.size() > 1) {
					refusals.add("ERROR: " + entry.getKey() + ": the object is listed for the classes " + String.join(", ", classes)
							+ " of one inheritance hierarchy, but an object can be listed for one class only. "
							+ "The model validator does not search with this configuration.");
				}
			}
		}
		return refusals;
	}

	private static String rootOf(String clazz, Map<String, String> parentOf) {
		String root = clazz;
		while (parentOf.containsKey(root)) {
			root = parentOf.get(root);
		}
		return root;
	}

	static void addObjects(String key, Configuration config, List<String> objects) {
		for (String element : config.getStringArray(key)) {
			String object = element.trim();
			if (object.startsWith("Set{")) {
				object = object.substring(4);
			}
			if (object.endsWith("}")) {
				object = object.substring(0, object.length() - 1);
			}
			object = object.trim();
			if (!object.isEmpty() && !object.equals(TypeConstants.UNDEFINED) && !object.equals(TypeConstants.UNDEFINED_SET)) {
				objects.add(object);
			}
		}
	}
}
