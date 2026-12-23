/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2004 Mark Richters, University of Bremen
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.tzi.use.uml.mm;

import org.tzi.use.uml.mm.commonbehavior.communications.MSignal;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.EnumType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Represents an imported model, encapsulating the actual model object that is being
 * imported into another model. The access to model elements is determined either by the value
 * of the wildcard attribute or the explicitly declared symbols.
 * @author Matthias Marschalk
 */
public class MImportedModel extends MModelElementImpl {
    private final MModel model;
    private final Boolean isWildcard;
    private final Set<String> elementIdentifiers;
    private ImportedInstances instances;

    public MImportedModel(MModel model, Boolean isWildcard, Set<String> elementIdentifiers) {
        super(model.name());
        this.model = model;
        this.isWildcard = isWildcard;
        this.elementIdentifiers = elementIdentifiers;
    }

    /**
     * Returns a collection of classes from the model that match the import criteria.
     *
     * @return collection of MClass objects based on filter criteria.
     */
    public Collection<MClass> getClasses() {
        return model.classes().stream().filter(c -> isElementImported(c.name()) &&
                isImportableIfAssociationClass(c)).toList();
    }

    /**
     * Returns the specified class, provided it passes the import criteria.
     *
     * @return MClass with the specified name if found, otherwise null
     */
    public MClass getClass(String name) {
        // Check if specified name contains model qualifier
        if (name.contains("#")) {
            return resolveQualifiedClass(name);
        }
        if (isWildcard || elementIdentifiers.contains(name)) {
            return model.classes().stream().filter(c -> c.name().equals(name) &&
                    isImportableIfAssociationClass(c)).findFirst().orElse(null);
        }
        return null;
    }

    /**
     * Resolves and returns the class corresponding to the given qualified class name
     * by searching in this model if the specified model name matches and otherwise iterating
     * through this model's imports.
     *
     * @param name The qualified name of the class to resolve, in the format "modelName::className".
     * @return resolved MClass object if found, otherwise null.
     */
    public MClass resolveQualifiedClass(String name) {
        MClass res = null;
        if (isElementImported(name)) {
             res = model.classes().stream()
                    .filter(c -> c.qualifiedName().equals(name))
                    .findFirst().orElse(null);
            if (res != null) {
                return res;
            }
        }

        for (MImportedModel importedModel : model.getImportedModels()) {
            res = importedModel.resolveQualifiedClass(name);
            if (res != null) {
                return res;
            }
        }
        return null;
    }

    /**
     * Returns a collection of data types from the model that match the import criteria.
     *
     * @return collection of MDataType objects based on filter criteria.
     */
    public Collection<MDataType> getDataTypes() {
        return model.dataTypes().stream().filter(c -> isElementImported(c.name())).toList();
    }

    /**
     * Returns the specified data type, provided it passes the import criteria.
     *
     * @return MDatatype with the specified name if found, otherwise null
     */
    public MDataType getDataType(String name) {
        if (name.contains("#")) {
            return resolveQualifiedDatatype(name);
        }
        if (isWildcard || elementIdentifiers.contains(name)) {
            return model.dataTypes().stream().filter(c -> c.name().equals(name)).findFirst().orElse(null);
        }
        return null;
    }

    /**
     * Resolves and returns the data type corresponding to the given qualified data type name
     * by searching in this model if the specified model name matches and otherwise iterating
     * through this model's imports.
     *
     * @param name The qualified name of the data type to resolve, in the format "modelName::datatypeName".
     * @return resolved MDataType object if found, otherwise null.
     */
    public MDataType resolveQualifiedDatatype(String name) {
        MDataType res = null;
        if (isElementImported(name)) {
            res = model.dataTypes().stream()
                    .filter(c -> c.qualifiedName().equals(name))
                    .findFirst().orElse(null);
            if (res != null) {
                return res;
            }
        }

        for (MImportedModel importedModel : model.getImportedModels()) {
            res = importedModel.resolveQualifiedDatatype(name);
            if (res != null) {
                return res;
            }
        }
        return null;
    }

    /**
     * Returns a collection of classifiers from the model that match the import criteria.
     *
     * @return collection of MClassifier objects based on filter criteria.
     */
    public Collection<MClassifier> getClassifiers() {
        return model.classifiers().stream().filter(c -> isElementImported(c.name())).toList();
    }

    /**
     * Returns a collection of enum types from the model that match the import criteria.
     *
     * @return collection of EnumType objects based on filter criteria.
     */
    public Collection<EnumType> getEnumTypes() {
        return model.enumTypes().stream().filter(c -> isElementImported(c.name())).toList();
    }

    /**
     * Returns the specified enum type, provided it passes the import criteria.
     *
     * @return EnumType with the specified name if found, otherwise null
     */
    public EnumType getEnumType(String name) {
        if (name.contains("#")) {
            return resolveQualifiedEnumType(name);
        }
        if (isWildcard || elementIdentifiers.contains(name)) {
            return model.enumTypes().stream().filter(c -> c.name().equals(name)).findFirst().orElse(null);
        }
        return null;
    }
    /**
     * Resolves and returns the data type corresponding to the given qualified data type name
     * by searching in this model if the specified model name matches and otherwise iterating
     * through this model's imports.
     *
     * @param name The qualified name of the data type to resolve, in the format "modelName::datatypeName".
     * @return resolved MDataType object if found, otherwise null.
     */
    public EnumType resolveQualifiedEnumType(String name) {
        EnumType res = model.enumTypes().stream()
                .filter(c -> c.qualifiedName().equals(name)).findFirst().orElse(null);
        if (res != null) {
            return res;
        }

        for (MImportedModel importedModel : model.getImportedModels()) {
            res = importedModel.resolveQualifiedEnumType(name);
            if (res != null) {
                return res;
            }
        }
        return null;
    }

    /**
     * Returns a collection of associations from the model that match the import criteria.
     * The classes present in the association must be local to the model and part of the
     * imported symbols (or imported by wildcard).
     *
     * @return a collection of MAssociation objects filtered based on the import criteria
     */
    public Collection<MAssociation> getAssociations() {
        return model.associations().stream()
                .filter(c -> isElementImported(c.name()) && missingEnd(c) == null)
                .toList();
    }

    /**
     * Retrieves the association with the specified name that matches the import criteria.
     * The classes present in the association must be local to the model and part of the
     * imported symbols (or imported by wildcard).
     *
     * @return the MAssociation object with the specified name if it meets the criteria, otherwise null
     */
    public MAssociation getAssociation(String name) {
        return getAssociations().stream().filter(c -> c.name().equals(name)).findFirst().orElse(null);
    }

    /**
     * Returns the class of the first association end that this import does not bring in, or null if it brings in
     * the class of every end. An end can be a class that the imported file imports itself. Such a class is not
     * part of this import.
     */
    public MClass missingEnd(MAssociation association) {
        return association.associationEnds().stream().map(MAssociationEnd::cls)
                .filter(c -> c.model() != model || !isElementImported(c.name())).findFirst().orElse(null);
    }

    /**
     * Returns an MAssociationClass with the specified name if it matches the import criteria.
     * If wildcard import is enabled, all association ends of the association class must have classes local to the model.
     * If wildcard import is not enabled, both the association and its related classes must be explicitly imported.
     *
     * @return MAssociationClass matching the specified name and meeting
     *         the import criteria, null if no such association class found
     */
    public MAssociationClass getAssociationClass(String name) {
        MClass cls = getClass(name);
        return cls instanceof MAssociationClass c && missingEnd(c) == null ? c : null;
    }

    /**
     * Returns the invariants of every class and data type that can have instances because of this import.
     * The context of an invariant can be a superclass or another class that the import does not name, and
     * it can be declared in a file that the imported file imports.
     *
     * @return collection of MClassInvariant objects, each once.
     */
    public Collection<MClassInvariant> getClassInvariants() {
        Set<MClassifier> classifiers = instances().classifiers();
        Set<MClassInvariant> invariants = new LinkedHashSet<>();
        for (MClassifier c : classifiers) {
            c.model().classInvariants().stream().filter(inv -> inv.cls().equals(c)).forEach(invariants::add);
        }
        return invariants;
    }

    /**
     * Returns the names of the constants of the model that this import brings in. A wildcard brings in every
     * constant. Any other import brings in the constants that the code of its instances reads, and those that
     * share an assumption with them.
     */
    public Set<String> getConstants() {
        if (isWildcard) {
            return model.constants().keySet();
        }
        Set<String> constants = new LinkedHashSet<>(instances().constants());
        boolean grows = !constants.isEmpty();
        while (grows) {
            grows = false;
            for (Expression e : model.assumptions().values()) {
                Set<String> read = ImportedInstances.constantsReadBy(e);
                grows |= !Collections.disjoint(read, constants) && constants.addAll(read);
            }
        }
        return constants;
    }

    /**
     * Returns the names of the assumptions of the model that this import brings in: all of them for a wildcard,
     * otherwise those that read a constant of {@link #getConstants()}.
     */
    public Collection<String> getAssumptions() {
        Set<String> constants = getConstants();
        return model.assumptions().keySet().stream().filter(name -> isWildcard || !Collections.disjoint(
                ImportedInstances.constantsReadBy(model.assumptions().get(name)), constants)).toList();
    }

    private ImportedInstances instances() {
        if (instances == null) {
            List<MClassifier> creatable = new ArrayList<>();
            addCreatable(creatable, Collections.newSetFromMap(new IdentityHashMap<>()));
            instances = new ImportedInstances(creatable);
        }
        return instances;
    }

    /** Collects what the importing model can name: a qualified name reaches the imports of an imported model. */
    private void addCreatable(List<MClassifier> creatable, Set<MImportedModel> visited) {
        if (visited.add(this)) {
            creatable.addAll(getClasses());
            creatable.addAll(getDataTypes());
            model.getImportedModels().forEach(i -> i.addCreatable(creatable, visited));
        }
    }

    /**
     * Returns all class invariants that belong to the specified set of classes.
     *
     * @return a collection of MClassInvariant objects associated with the specified classes
     */
    public Collection<MClassInvariant> getAllClassInvariants(Set<MClass> classes) {
        return getClassInvariants().stream()
                .filter(inv -> classes.contains(inv.cls())).collect(Collectors.toSet());
    }

    /**
     * Retrieves the class invariant with the specified qualified name (cls::inv) from {@link #getClassInvariants()}.
     *
     * @return MClassInvariant with the specified name if this import brings it in, otherwise null.
     */
    public MClassInvariant getClassInvariant(String name) {
        return getClassInvariants().stream().filter(c -> c.qualifiedName().equals(name)).findFirst().orElse(null);
    }

    /**
     * Returns a collection of pre- and postconditions that match the import criteria.
     * Filters based on wildcard operator or whether the class of the pre-/postcondition is included
     * in the imported symbols.
     *
     * @return a collection of MPrePostCondition objects filtered by the import criteria.
     */
    public Collection<MPrePostCondition> getPrePostConditions() {
        return model.prePostConditions().stream()
                .filter(c -> isElementImported(c.cls().name())).toList();
    }

    /**
     * Returns a collection of signals from the model that match the import criteria.
     *
     * @return collection of MSignal objects based on filter criteria.
     */
    public Collection<MSignal> getSignals() {
        return model.getSignals().stream().filter(c -> isElementImported(c.name())).toList();
    }

    /**
     * Returns the specified signal, provided it passes the import criteria.
     *
     * @return MSignal with the specified name if found, otherwise null
     */
    public MSignal getSignal(String name) {
        if (isWildcard || elementIdentifiers.contains(name)) {
            return model.getSignals().stream().filter(c -> c.name().equals(name))
                    .findFirst().orElse(null);
        }
        return null;
    }

    /**
     * Helper method to determine if element is imported, i.e. either the wildcard symbol is used or the element
     * is imported explicitly (Unqualified/Qualified). This method should only be used when the distinction
     * between qualified and unqualified elements does not matter. When retrieving classes, cls.name() should
     * be checked for un-/qualified import, or when name argument is qualified anyway.
     */
    private boolean isElementImported(String name) {
        if (isWildcard) {
            return true;
        }

        String[] parts = name.split("#");
        if (parts.length == 2) {
            if (!parts[0].equals(model.name())) {
                return false;
            }
            return elementIdentifiers.contains(name) || elementIdentifiers.contains(parts[1]);
        }

        return elementIdentifiers.contains(parts[0]) || elementIdentifiers.contains(model.name() + "#" + parts[0]);
    }

    private boolean isImportableIfAssociationClass(MClass cls) {
        return !(cls instanceof MAssociationClass c) || missingEnd(c) == null;
    }

    public MModel getModel() {
        return model;
    }

    @Override
    public void processWithVisitor(MMVisitor v) {
        v.visitModel(model);
    }
}
