package org.tzi.kodkod.model.config.impl;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

import org.apache.commons.configuration.Configuration;
import org.apache.commons.configuration.ConfigurationException;
import org.apache.commons.configuration.ConversionException;
import org.apache.commons.configuration.PropertiesConfiguration;
import org.apache.log4j.Logger;
import org.tzi.kodkod.KodkodQueryCache;
import org.tzi.kodkod.helper.LogMessages;
import org.tzi.kodkod.model.iface.IAssociation;
import org.tzi.kodkod.model.iface.IAssociationClass;
import org.tzi.kodkod.model.iface.IAttribute;
import org.tzi.kodkod.model.iface.IClass;
import org.tzi.kodkod.model.iface.IInvariant;
import org.tzi.kodkod.model.iface.IModel;
import org.tzi.kodkod.model.impl.Range;
import org.tzi.kodkod.model.impl.UnionAssociation;
import org.tzi.kodkod.model.type.ConfigurableType;
import org.tzi.kodkod.model.type.IntegerType;
import org.tzi.kodkod.model.type.RealType;
import org.tzi.kodkod.model.type.SetType;
import org.tzi.kodkod.model.type.StringType;
import org.tzi.kodkod.model.type.Type;
import org.tzi.kodkod.model.type.TypeAtoms;
import org.tzi.kodkod.model.type.TypeConstants;
import org.tzi.kodkod.model.visitor.SimpleVisitor;

/**
 * Visitor to configure the model with the data from a given configuration file.
 * 
 * @author Hendrik Reitmann
 * 
 */
public class PropertyConfigurationVisitor extends SimpleVisitor {

	private static final Logger LOG = Logger.getLogger(PropertyConfigurationVisitor.class);

	private final Configuration config;
	private final Map<String, List<String>> classSpecificValues = new HashMap<String, List<String>>();
	private final Map<String, String> objectAtoms = new HashMap<String, String>();
	private final Set<String> ambiguousObjects = new HashSet<String>();
	private final Map<String, Integer> classMinObjects = new HashMap<String, Integer>();
	private final Map<ConfigurableType, List<String[]>> typeSpecificValues = new HashMap<ConfigurableType, List<String[]>>();
	private final Map<ConfigurableType, TypeConfigurator> typeConfigurators = new HashMap<ConfigurableType, TypeConfigurator>();
	private final List<String> warnings = new ArrayList<String>();
	private final PrintWriter warningsOut;
	private final List<String> errors = new ArrayList<String>();

	public PropertyConfigurationVisitor(Configuration c, PrintWriter warningsOut) {
		config = c;
		this.warningsOut = warningsOut;
	}
	
	public PropertyConfigurationVisitor(String file, PrintWriter warningsOut) throws ConfigurationException {
		this(new PropertiesConfiguration(file), warningsOut);
	}

	@Override
	public void visitModel(IModel model) {
		readObjectAtoms(model);
		iterate(model.classes().iterator());
		// An attribute reads the object lists of its subclasses, so every class list is stored before any attribute.
		for (IClass clazz : model.classes()) {
			iterate(clazz.attributes().iterator());
		}
		iterate(model.associations().iterator());
		iterate(model.typeFactory().configurableTypes().iterator());

		setModelConfigurator(model);
	}

	@Override
	public void visitClass(IClass clazz) {
		String name = clazz.name();
		if (clazz instanceof IAssociationClass) {
			name += "_ac";
		}

		classSpecificValues.put(clazz.name(), new ArrayList<String>());
		List<String[]> values = new ArrayList<String[]>();
		for (String element : readSingleElements(name)) {
			element = element.trim();
			if (!(element.equals(TypeConstants.UNDEFINED) || element.equals(TypeConstants.UNDEFINED_SET))) {
				values.add(new String[] { element });
				classSpecificValues.get(clazz.name()).add(element);
			}
		}

		ClassConfigurator configurator = setClassConfigurator(clazz, values);
		clazz.objectType().setValues(values);
		clazz.objectType().setValueSize(configurator.getMax());
		
		iterate(clazz.invariants().iterator());
	}

	@Override
	public void visitAttribute(IAttribute attribute) {
		IClass owner = attribute.owner();
		String className = owner.name();

		List<String[]> specificValues = new ArrayList<String[]>();
		Set<String[]> typeSpecificValues = new HashSet<String[]>();
		Set<String> domainValues = new HashSet<String>();

		domainValues.addAll(readAttributeValues(attribute.type(), className + "_" + attribute.name(), typeSpecificValues));

		readSpecificAttributeValues(attribute, owner, specificValues, typeSpecificValues);

		setAttributeConfigurator(attribute, className, specificValues, domainValues);
		addTypeSpecificValues(attribute.type(), typeSpecificValues);
	}

	@Override
	public void visitAssociation(IAssociation association) {
		setAssociationConfigurator(association, readComplexElements(association));
	}

	@Override
	public void visitInvariant(IInvariant invariant) {
		String name = invariant.qualifiedName().replaceFirst("::", "_");
		String status = config.getString(name);
		invariant.reset();
		if (status != null) {
			try {
				String state = PropertyEntry.readInvariantState(invariant.qualifiedName(), status);
				if (state.equals(PropertyEntry.INVARIANT_NEGATE)) {
					invariant.negate();
				} else if (state.equals(PropertyEntry.INVARIANT_INACTIVE)) {
					invariant.deactivate();
				} else {
					invariant.activate();
				}
			} catch (ConversionException e) {
				error(LogMessages.configurationValueError + ": " + e.getMessage());
			}
		}
	}

	@Override
	public void visitIntegerType(IntegerType integerType) {
		if (typeConfigurators.get(integerType) == null) {
			typeConfigurators.put(integerType, new IntegerConfigurator());
		}
		super.visitIntegerType(integerType);
	}

	@Override
	public void visitStringType(StringType stringType) {
		if (typeConfigurators.get(stringType) == null) {
			typeConfigurators.put(stringType, new StringConfigurator());
		}
		super.visitStringType(stringType);
	}

	@Override
	public void visitRealType(RealType realType) {
		if (typeConfigurators.get(realType) == null) {
			typeConfigurators.put(realType, new RealConfigurator());
		}

		String stepName = realType.name() + PropertyEntry.realStep;
		double step = config.getDouble(stepName, DefaultConfigurationValues.realStep);
		if (step >= DefaultConfigurationValues.realStepMinimum) {
			((RealConfigurator) typeConfigurators.get(realType)).setStep(step);
		} else {
			error(stepName + ": " + LogMessages.realStepConfigError(step));
		}

		super.visitRealType(realType);
	}

	@Override
	public void visitConfigurableType(ConfigurableType type) {
		readTypeValues(type, type.name());

		TypeConfigurator configurator = typeConfigurators.get(type);
		List<String[]> specificValues = typeSpecificValues.get(type);
		if(specificValues.size() > 0){
			configurator.setSpecificValues(specificValues);
		}

		if (type.isReal()) {
			setRealRange(type, (RealConfigurator) configurator);
			type.setConfigurator(configurator);
			super.visitConfigurableType(type);
			return;
		}

		int min;
		int max;
		int defaultMin;
		int defaultMax;
		if (type.isInteger()) {
			min = readSize(type.name() + PropertyEntry.integerValuesMin, Integer.MIN_VALUE, true);
			max = readSize(type.name() + PropertyEntry.integerValuesMax, Integer.MIN_VALUE, true);
			
			defaultMin = DefaultConfigurationValues.integerMin;
			defaultMax = DefaultConfigurationValues.integerMax;
		} else if (type.isString()) {
			min = readSize(type.name() + PropertyEntry.stringValuesMin, Integer.MIN_VALUE, false);
			max = readSize(type.name() + PropertyEntry.stringValuesMax, Integer.MIN_VALUE, false);
			
			defaultMin = DefaultConfigurationValues.stringMin;
			defaultMax = DefaultConfigurationValues.stringMax;
		}
		else {
			error("Unknown Configurable Type");
			return;
		}
		
		if(min != Integer.MIN_VALUE || max != Integer.MIN_VALUE){
			if(min == Integer.MIN_VALUE){
				min = defaultMin;
			}
			if(max == Integer.MIN_VALUE){
				max = defaultMax;
			}
			
			try {
				List<Range> ranges = new ArrayList<Range>();
				ranges.add(new Range(min, max));
				configurator.setRanges(ranges);
			} catch (Exception e) {
				error(e.getMessage());
			}
		}

		type.setConfigurator(configurator);
		super.visitConfigurableType(type);
	}

	protected void setModelConfigurator(IModel model) {
		ModelConfigurator configurator;
		if (model.getConfigurator() instanceof ModelConfigurator) {
			configurator = (ModelConfigurator) model.getConfigurator();
		} else {
			configurator = new ModelConfigurator(model);
			model.setConfigurator(configurator);
		}

		String cyclefreenessState = config.getString(PropertyEntry.aggregationcyclefreeness,
				DefaultConfigurationValues.AGGREGATIONCYCLEFREENESS ? "on" : "off" );
		try {
			configurator.setAggregationCycleFreeness(
					PropertyEntry.readOnOff(PropertyEntry.aggregationcyclefreeness, cyclefreenessState));
		} catch (ConversionException e) {
			error(LogMessages.configurationValueError + ": " + e.getMessage());
		}

		String forbiddensharingState = config.getString(PropertyEntry.forbiddensharing,
				DefaultConfigurationValues.FORBIDDENSHARING ? "on" : "off");
		try {
			configurator.setForbiddensharing(PropertyEntry.readOnOff(PropertyEntry.forbiddensharing, forbiddensharingState));
		} catch (ConversionException e) {
			error(LogMessages.configurationValueError + ": " + e.getMessage());
		}
	}

	/**
	 * Sets the configurator for a class.
	 */
	protected ClassConfigurator setClassConfigurator(IClass clazz, List<String[]> values) {
		ClassConfigurator configurator;
		if (KodkodQueryCache.INSTANCE.isQueryEnabled()) {
			configurator = new ClassQueryConfigurator();
		} else {
			configurator = new ClassConfigurator();
		}

		if(values.size() > 0){
			configurator.setSpecificValues(values);
		}
		int min = readSize(clazz.name() + PropertyEntry.objMin, DefaultConfigurationValues.objectsPerClassMin, false);
		classMinObjects.put(clazz.name(), min);
		configurator.setLimits(min, readSize(clazz.name() + PropertyEntry.objMax, DefaultConfigurationValues.objectsPerClassMax, false));
		clazz.setConfigurator(configurator);
		return configurator;
	}

	/**
	 * Sets the configurator for an attribute.
	 */
	protected void setAttributeConfigurator(IAttribute attribute, String className, List<String[]> specificValues, Set<String> domainValues) {
		String searchName = className + "_" + attribute.name();
		AttributeConfigurator configurator = new AttributeConfigurator(attribute);
		configurator.setSpecificValues(specificValues);
		configurator.setDomainValues(domainValues);
		configurator.setLimits(readSize(searchName + PropertyEntry.attributeDefValuesMin, DefaultConfigurationValues.attributesPerClassMin, false),
				readSize(searchName + PropertyEntry.attributeDefValuesMax, DefaultConfigurationValues.attributesPerClassMax, false));
		configurator.setCollectionSize(readSize(searchName + PropertyEntry.attributeColSizeMin, DefaultConfigurationValues.attributesColSizeMin, false),
				readSize(searchName + PropertyEntry.attributeColSizeMax, DefaultConfigurationValues.attributesColSizeMax, false));
		attribute.setConfigurator(configurator);
	}

	/**
	 * Sets a configurator for an association.
	 */
	protected void setAssociationConfigurator(IAssociation association, List<String[]> values) {
		AssociationConfigurator configurator = new AssociationConfigurator();
		if(values.size() > 0){
			configurator.setSpecificValues(values);
		}
		String minName = association.name() + PropertyEntry.linksMin;
		String maxName = association.name() + PropertyEntry.linksMax;
		int min;
		int max;
		if (association instanceof UnionAssociation) {
			// its links follow from its subsetting associations: no default number of links
			min = readSize(minName, 0, false);
			max = readSize(maxName, -1, false);
		} else {
			min = readSize(minName, DefaultConfigurationValues.linksPerAssocMin, false);
			max = readSize(maxName, DefaultConfigurationValues.linksPerAssocMax, false);
		}
		// Without a max key the default max applies, and the listed links still raise it.
		if (config.containsKey(maxName) && max != -1 && max < values.size()) {
			error(LogMessages.linksMaxBelowListedLinksError(maxName, max, values.size()));
		}
		configurator.setLimits(min, max);
		association.setConfigurator(configurator);
	}

	/**
	 * Reads a number for the given name.
	 */
	private int readSize(String name, int errorValue, boolean allowNegative) {
		int limit = 0;
		try {
			limit = config.getInt(name);
			if (!allowNegative && limit < -1) {
				limit = 0;
			}
		} catch (ConversionException e) {
			warning(name + ": " + LogMessages.sizeConfigWarning(name));
			limit = errorValue;
		} catch (NoSuchElementException e) {
			limit = errorValue;
		}
		return limit;
	}
	
	/**
	 * Sets the Real bounds as the file gives them. A bound the file does not set takes its default.
	 */
	private void setRealRange(ConfigurableType type, RealConfigurator configurator) {
		double min = readRealBound(type.name() + PropertyEntry.realValuesMin);
		double max = readRealBound(type.name() + PropertyEntry.realValuesMax);
		if (Double.isNaN(min) && Double.isNaN(max)) {
			return;
		}
		if (Double.isNaN(min)) {
			min = DefaultConfigurationValues.realMin;
		}
		if (Double.isNaN(max)) {
			max = DefaultConfigurationValues.realMax;
		}
		configurator.setRealRange(min, max);
	}

	/**
	 * Reads a Real bound without rounding. Returns NaN when the file does not set a number.
	 */
	private double readRealBound(String name) {
		try {
			return config.getDouble(name);
		} catch (ConversionException e) {
			warning(name + ": " + LogMessages.sizeConfigWarning(name));
			return Double.NaN;
		} catch (NoSuchElementException e) {
			return Double.NaN;
		}
	}

	/**
	 * Reads the concrete type values.
	 */
	private void readTypeValues(Type type, String typeName) {
		List<String[]> values = getTypeSpecificValues(type);
		for (String element : readSingleElements(typeName)) {
			element = element.trim().replaceAll("'", "");
			if(!element.isEmpty()){
				values.add(new String[] { element });
			}
		}
	}

	/**
	 * Reads a single value for the given name
	 */
	private String[] readSingleElements(String name) {
		String[] elements = config.getStringArray(name);
		if (elements.length == 0) {
			return elements;
		} else {
			if (elements.length == 1 && elements[0].equals(TypeConstants.UNDEFINED_SET)) {
				return new String[] { TypeConstants.UNDEFINED_SET };
			}
		}

		checkSetSyntax(elements[0], elements[elements.length - 1], name, "Set{a,b,c}");

		elements[0] = elements[0].substring(4);
		elements[elements.length - 1] = elements[elements.length - 1].replaceAll("}", "");

		return elements;
	}

	/**
	 * Reads a set of values.
	 */
	private List<String[]> readComplexElements(IAssociation association) {
		String name = association.name();
		List<String[]> elements = new ArrayList<String[]>();

		Object property = config.getProperty(name);
		if (property != null) {
			String input = property.toString();
			input = input.substring(1, input.length() - 1);

			checkSetSyntax(input, input, name, "Set{(a1,b1),(a2,b2)}");

			input = input.substring(4, input.length() - 1);
			String[] splits = input.split("\\)");

			for (String split : splits) {
				split = split.substring(split.indexOf("(") + 1);
				String[] singleElements = split.split(",");

				int j = 0;
				String[] element = new String[singleElements.length];
				for (int i = 0; i < singleElements.length; i++) {
					element[i] = singleElements[i].trim();

					String className;
					if (i == 0 && association.associationClass() != null) {
						className = association.associationClass().name();
					} else {
						className = association.associationEnds().get(j).associatedClass().name();
						j++;
					}

					checkComplexElement(name, split, element[i], className);
				}
				elements.add(element);
			}
		}

		return elements;
	}

	private void checkComplexElement(String name, String input, String element, String className) {
		if (!classSpecificValues.get(className).contains(element)) {

			if (element.startsWith(className.toLowerCase())) {
				String number = element.substring(className.length());
				try {
					int nbr = Integer.parseInt(number);
					if (!(nbr > classSpecificValues.get(className).size() && nbr <= classMinObjects.get(className))) {
						complexElementError(name,input, element, className);
					}
				} catch (NumberFormatException e) {
					complexElementError(name,input, element, className);
				}
			} else {
				complexElementError(name,input, element, className);
			}
		}
	}

	private void complexElementError(String name, String input, String element, String className) {
		String error = name + ": (" + input + ") at element " + element + ": " + LogMessages.complexElementConfigError(className);
		error(error);
	}

	private void checkSetSyntax(String start, String end, String name, String syntax) {
		if (!start.startsWith("Set{") || !end.endsWith("}")) {
			error(name + ": " + LogMessages.setSyntaxConfigError(syntax));
		}
	}

	/**
	 * Adds the specific values of a type.
	 */
	private void addTypeSpecificValues(Type type, Collection<String[]> typeSpecificValues) {
		if (type.isSet()) {
			type = ((SetType) type).elemType();
		}

		if (type instanceof ConfigurableType) {
			List<String[]> values = getTypeSpecificValues(type);

			if (type.isString() || type.isReal()) {
				for (String[] value : typeSpecificValues) {
					values.add(new String[] { value[0] });
				}
			} else if (type.isInteger()) {
				values.addAll(typeSpecificValues);
			}
		}
	}

	/**
	 * Returns the stored specific values of a type.
	 */
	private List<String[]> getTypeSpecificValues(Type type) {
		if (typeSpecificValues.get(type) == null) {
			typeSpecificValues.put((ConfigurableType) type, new ArrayList<String[]>());
		}

		return typeSpecificValues.get(type);
	}

	/**
	 * Returns the stored specific values of a class.
	 */
	private Map<IClass, List<String>> getClassSpecificValues(IClass clazz) {
		Map<IClass, List<String>> allSpecificValues = new HashMap<IClass, List<String>>();
		List<String> values = classSpecificValues.get(clazz.name());

		if (values != null) {
			allSpecificValues.put(clazz, values);
		}
		for (IClass child : clazz.children()) {
			allSpecificValues.putAll(getClassSpecificValues(child));
		}
		return allSpecificValues;
	}

	/**
	 * Reads the specific values for an attribute.
	 */
	private void readSpecificAttributeValues(IAttribute attribute, IClass owner, List<String[]> specificValues, Set<String[]> typeSpecificValues) {
		Map<IClass, List<String>> specificClassValues = getClassSpecificValues(owner);

		for (IClass clazz : specificClassValues.keySet()) {
			for (String object : specificClassValues.get(clazz)) {
				String searchName = object + "_" + attribute.name();
				// The object atom of the class that lists it, as the object type names it.
				String atom = clazz.name() + "_" + object;

				if (attribute.type().isSet()) {
					Set<String> values = readAttributeValues(attribute.type(), searchName, typeSpecificValues);

					for (String value : values) {
						specificValues.add(new String[] { atom, objectValue(attribute.type(), value) });
					}
				} else {
					String element = config.getString(searchName, null);
					if (element != null) {
						element = adjustElement(attribute.type(), element);
						specificValues.add(new String[] { atom, objectValue(attribute.type(), element) });

						if (!(element.equals(TypeConstants.UNDEFINED) || element.equals(TypeConstants.UNDEFINED_SET))) {
							typeSpecificValues.add(new String[] { element });
						}
					}
				}
			}
		}
	}

	/**
	 * Reads the values for an attribute.
	 */
	private Set<String> readAttributeValues(Type type, String readName, Set<String[]> typeSpecificValues) {
		Set<String> values = new HashSet<String>();
		for (String element : readSingleElements(readName)) {
			element = adjustElement(type, element);

			values.add(element);
			if (!(element.equals(TypeConstants.UNDEFINED) || element.equals(TypeConstants.UNDEFINED_SET))) {
				typeSpecificValues.add(new String[] { element });
			}
		}
		return values;
	}

	/**
	 * Names the atom of each object that a class list gives: <Class>_<object>, as the object type of the class names
	 * it. An object name listed for two classes of different hierarchies has no single atom, so it has none here.
	 */
	private void readObjectAtoms(IModel model) {
		for (IClass clazz : model.classes()) {
			String key = clazz instanceof IAssociationClass ? clazz.name() + "_ac" : clazz.name();
			List<String> objects = new ArrayList<String>();
			UnknownConfigurationKeys.addObjects(key, config, objects);
			for (String object : objects) {
				String atom = clazz.name() + "_" + object;
				String seen = objectAtoms.get(object);
				if (seen == null) {
					objectAtoms.put(object, atom);
				} else if (!seen.equals(atom)) {
					ambiguousObjects.add(object);
				}
			}
		}
	}

	/**
	 * The atom of an object, or the name itself when the object has no single atom.
	 */
	private String objectAtom(String object) {
		String atom = objectAtoms.get(object);
		return atom == null || ambiguousObjects.contains(object) ? object : atom;
	}

	/**
	 * The value of an object for an attribute, as the search reads it: an enumeration literal is the atom that
	 * names it, <Enum>_<literal>, and an object is the atom of the object.
	 */
	private String objectValue(Type type, String element) {
		Type elemType = type.isCollection() ? ((SetType) type).elemType() : type;
		if (element.equals(TypeConstants.UNDEFINED) || element.equals(TypeConstants.UNDEFINED_SET)) {
			return element;
		}
		if (elemType.isEnum()) {
			return ((TypeAtoms) elemType).name() + "_" + element;
		}
		if (elemType.isObjectType()) {
			return objectAtom(element);
		}
		return element;
	}

	/**
	 * Adjust an element.
	 */
	private String adjustElement(Type type, String element) {
		element = element.trim();
		if (element.equals(TypeConstants.UNDEFINED) || element.equals(TypeConstants.UNDEFINED_SET)) {
			return element;
		}

		if (type.isCollection()) {
			type = ((SetType) type).elemType();
		}

		if (type.isString()) {
			element = element.replaceAll("'", "");
		}
		return element;
	}
	
	public boolean containErrors(){
		return !errors.isEmpty();
	}
	
	private void warning(String warning){
		if(warnings.isEmpty()){
			warningsOut.write("Warnings during the configuration:");
		}
		warningsOut.write("\n" + warning);
		warnings.add(warning);
		LOG.warn(warning);
	}
	
	private void error(String error){
		errors.add(error);
		LOG.error(error);
	}
}
