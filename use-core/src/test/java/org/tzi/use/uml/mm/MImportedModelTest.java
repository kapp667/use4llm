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

import org.junit.Test;
import org.tzi.use.api.UseApiException;
import org.tzi.use.api.UseModelApi;
import org.tzi.use.gen.tool.GGenerator;
import org.tzi.use.gen.tool.GGeneratorArguments;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.commonbehavior.communications.MSignal;
import org.tzi.use.uml.ocl.type.EnumType;
import org.tzi.use.uml.ocl.value.IntegerValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.uml.sys.MSystemException;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Test class for {@code MImportedModel} tests if imported elements are retrieved
 * correctly by the root model based on the filter rules (wildcard or symbol table).
 * @author Matthias Marschalk
 */
public class MImportedModelTest {

    // Classes
    @Test
    public void testGetClassesWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClass> classes = rootModel.getClassesIncludingImports();
            assertEquals(3, classes.size());
            assertTrue(classes.contains(rootModel.getClass("RootClass")));
            assertTrue(classes.contains(model.getClass("Person")));
            assertTrue(classes.contains(model.getClass("Company")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassesWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClass> classes = rootModel.getClassesIncludingImports();
            assertEquals(2, classes.size());
            assertTrue(classes.contains(rootModel.getClass("RootClass")));
            assertTrue(classes.contains(model.getClass("Person")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassesWithImportableAssociationClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClass> classes = rootModel.getClassesIncludingImports();
            assertEquals(4, classes.size());
            assertTrue(classes.contains(rootModel.getClass("RootClass")));
            assertTrue(classes.contains(model.getClass("Person")));
            assertTrue(classes.contains(model.getClass("Company")));
            assertTrue(classes.contains(model.getClass("Job")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassesWithNotImportableAssociationClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person", "Job"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClass> classes = rootModel.getClassesIncludingImports();
            assertEquals(2, classes.size());
            assertTrue(classes.contains(rootModel.getClass("RootClass")));
            assertTrue(classes.contains(model.getClass("Person")));
            assertFalse(classes.contains(model.getClass("Job")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassesWithQualifiedClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("PersonCompany#Person", "Job"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClass> classes = rootModel.getClassesIncludingImports();
            assertEquals(2, classes.size());
            assertTrue(classes.contains(rootModel.getClass("RootClass")));
            assertTrue(classes.contains(rootModel.getClass("PersonCompany#Person")));
            assertFalse(classes.contains(model.getClass("Job")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClass("Person"), rootModel.getClass("Person"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Company"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClass("Company"), rootModel.getClass("Company"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Company"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNull(rootModel.getClass("Person"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassWithImportableAssociationClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClass("Job"), rootModel.getClass("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassWithNotImportableAssociationClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person", "Job"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNotNull(model.getClass("Job"));
            assertNull(rootModel.getClass("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassWithQualifiedClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("PersonCompany#Person", "Job"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(rootModel.getClass("PersonCompany#Person"), model.getClass("Person"));
            assertNull(rootModel.getClass("Person"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testResolveQualifiedClass() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MModel transitiveModel = createTransitiveImportedModel();
        MImportedModel transitiveImportedModel = new MImportedModel(transitiveModel, true, null);
        try {
            model.addImportedModel(transitiveImportedModel);
            MImportedModel importedModel = new MImportedModel(model, false, Set.of("Company"));
            rootModel.addImportedModel(importedModel);
            assertEquals(transitiveModel.getClass("TransitiveClass"),
                    rootModel.getClass("TransitiveModel#TransitiveClass"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // DataTypes
    @Test
    public void testGetDataTypesWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MDataType> dataTypes = rootModel.getDataTypesIncludingImports();
            assertEquals(3, dataTypes.size());
            assertTrue(dataTypes.contains(rootModel.getDataType("RootDataType")));
            assertTrue(dataTypes.contains(model.getDataType("Date")));
            assertTrue(dataTypes.contains(model.getDataType("Time")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetDataTypesWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Date"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MDataType> dataTypes = rootModel.getDataTypesIncludingImports();
            assertEquals(2, dataTypes.size());
            assertTrue(dataTypes.contains(rootModel.getDataType("RootDataType")));
            assertTrue(dataTypes.contains(model.getDataType("Date")));
            assertFalse(dataTypes.contains(model.getDataType("Time")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetDataTypesWithQualifiedDataType() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Date", "Dates#Time"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MDataType> dataTypes = rootModel.getDataTypesIncludingImports();
            assertEquals(3, dataTypes.size());
            assertTrue(dataTypes.contains(rootModel.getDataType("RootDataType")));
            assertTrue(dataTypes.contains(model.getDataType("Date")));
            assertTrue(dataTypes.contains(rootModel.getDataType("Dates#Time")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetDataTypeWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getDataType("Date"), rootModel.getDataType("Date"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetDataTypeWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Date"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getDataType("Date"), rootModel.getDataType("Date"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetDataTypeNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Time"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNull(rootModel.getDataType("Date"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testResolveQualifiedDataType() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MModel transitiveModel = createTransitiveImportedModel();
        MImportedModel transitiveImportedModel = new MImportedModel(transitiveModel, true, null);
        try {
            model.addImportedModel(transitiveImportedModel);
            MImportedModel importedModel = new MImportedModel(model, false, Set.of("Company"));
            rootModel.addImportedModel(importedModel);
            assertEquals(transitiveModel.getDataType("TransitiveDataType"),
                    rootModel.getDataType("TransitiveModel#TransitiveDataType"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // Classifiers
    @Test
    public void testGetClassifiersWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassifier> classifiers = rootModel.getClassifiersIncludingImports();
            assertEquals(5, classifiers.size());
            assertTrue(classifiers.contains(rootModel.getClass("RootClass")));
            assertTrue(classifiers.contains(rootModel.getDataType("RootDataType")));
            assertTrue(classifiers.contains(model.getClass("Person")));
            assertTrue(classifiers.contains(model.getClass("Company")));
            assertTrue(classifiers.contains(model.getDataType("Date")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassifiersWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person", "Date"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassifier> classifiers = rootModel.getClassifiersIncludingImports();
            assertEquals(4, classifiers.size());
            assertTrue(classifiers.contains(rootModel.getClass("RootClass")));
            assertTrue(classifiers.contains(rootModel.getDataType("RootDataType")));
            assertTrue(classifiers.contains(model.getClass("Person")));
            assertTrue(classifiers.contains(model.getDataType("Date")));
            assertFalse(classifiers.contains(model.getClass("Company")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassifierWithWildcard() {
        // Tests getClassifier on root model, since the method calls getClass, getDataType, etc. which also check
        // imported models
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClassifier("Person"), rootModel.getClass("Person"));
            assertEquals(model.getClassifier("Date"), rootModel.getDataType("Date"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassifierWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person", "Date"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClass("Person"), rootModel.getClass("Person"));
            assertEquals(model.getClassifier("Date"), rootModel.getDataType("Date"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassifierNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person", "Date"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNull(rootModel.getClassifier("Company"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassifierQualified() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassesAndDataType();
        MModel transitiveModel = createTransitiveImportedModel();
        MImportedModel transitiveImportedModel = new MImportedModel(transitiveModel, true, null);
        try {
            model.addImportedModel(transitiveImportedModel);
            MImportedModel importedModel = new MImportedModel(model, false, Set.of("Company"));
            rootModel.addImportedModel(importedModel);
            assertEquals(transitiveModel.getClassifier("TransitiveModel#TransitiveClass"),
                    rootModel.getClassifier("TransitiveClass")
                    );
            assertEquals(transitiveModel.getClassifier("TransitiveModel#TransitiveDataType"),
                    rootModel.getClassifier("TransitiveDataType")
                    );
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // EnumTypes
    @Test
    public void testGetEnumTypesWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithEnum();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<EnumType> enums = rootModel.getEnumTypesIncludingImports();
            assertEquals(3, enums.size());
            assertTrue(enums.contains(rootModel.enumType("RootEnum")));
            assertTrue(enums.contains(rootModel.enumType("colors")));
            assertTrue(enums.contains(rootModel.enumType("colors2")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetEnumTypesWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithEnum();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("colors"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<EnumType> enums = rootModel.getEnumTypesIncludingImports();
            assertEquals(2, enums.size());
            assertTrue(enums.contains(rootModel.enumType("RootEnum")));
            assertTrue(enums.contains(rootModel.enumType("colors")));
            assertFalse(enums.contains(rootModel.enumType("colors2")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetEnumTypesWithQualifiedEnumType() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithEnum();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Color#colors"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<EnumType> enums = rootModel.getEnumTypesIncludingImports();
            assertEquals(2, enums.size());
            assertTrue(enums.contains(rootModel.enumType("RootEnum")));
            assertTrue(enums.contains(rootModel.enumType("Color#colors")));
            assertFalse(enums.contains(rootModel.enumType("colors2")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testResolveQualifiedEnumType() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClasses();
        MModel transitiveModel = createTransitiveImportedModel();
        MImportedModel transitiveImportedModel = new MImportedModel(transitiveModel, true, null);
        try {
            model.addImportedModel(transitiveImportedModel);
            MImportedModel importedModel = new MImportedModel(model, false, Set.of("TransitiveEnum"));
            rootModel.addImportedModel(importedModel);
            assertEquals(transitiveModel.getDataType("TransitiveEnum"),
                    rootModel.getDataType("TransitiveModel#TransitiveEnum"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // Associations
    @Test
    public void testGetAssociationsWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MAssociation> associations = rootModel.getAssociationsIncludingImports();
            assertEquals(3, associations.size());
            assertTrue(associations.contains(rootModel.getAssociation("RootAssociation")));
            assertTrue(associations.contains(model.getAssociation("Job")));
            assertTrue(associations.contains(model.getAssociation("isBoss")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationsWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person", "Company"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MAssociation> associations = rootModel.getAssociationsIncludingImports();
            assertEquals(2, associations.size());
            assertTrue(associations.contains(rootModel.getAssociation("RootAssociation")));
            assertTrue(associations.contains(model.getAssociation("Job")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationsNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person", "Company"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MAssociation> associations = rootModel.getAssociationsIncludingImports();
            assertEquals(2, associations.size());
            assertFalse(associations.contains(model.getAssociation("isBoss")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationsEndsNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MAssociation> associations = rootModel.getAssociationsIncludingImports();
            assertEquals(1, associations.size());
            assertFalse(associations.contains(model.getAssociation("Job")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationsEndNotLocalToModel() {
        MModel rootModel = createRootModel();
        MModel model = createModelWithImportedAssociationEnd();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MAssociation> associations = rootModel.getAssociationsIncludingImports();
            assertEquals(3, associations.size());
            assertNotNull(model.getAssociation("TransitiveEnds"));
            assertNull(rootModel.getAssociation("TransitiveEnds"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getAssociation("Job"), rootModel.getAssociation("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person", "Company"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getAssociation("Job"), rootModel.getAssociation("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person", "Company"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNotNull(model.getAssociation("isBoss"));
            assertNull(rootModel.getAssociation("isBoss"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationEndsNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Job", "Person"));
        try {
            rootModel.addImportedModel(importedModel);
            assertNotNull(model.getAssociation("Job"));
            assertNull(rootModel.getAssociation("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAssociationEndNotLocalToModel() {
        MModel rootModel = createRootModel();
        MModel model = createModelWithImportedAssociationEnd();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertNotNull(model.getAssociation("TransitiveEnds"));
            assertNull(rootModel.getAssociation("TransitiveEnds"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // AssociationClass
    @Test
    public void testGetAssociationClassWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocClass();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getAssociationClass("Job"), rootModel.getAssociationClass("Job"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassInvariantsWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassInvariant> invariants = rootModel.getClassInvariantsIncludingImports();
            assertEquals(2, invariants.size());
            assertTrue(invariants.contains(rootModel.getClassInvariant("RootClass::RootInv")));
            assertTrue(invariants.contains(model.getClassInvariant("Person::testInv")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassInvariantsWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassInvariant> invariants = rootModel.getClassInvariantsIncludingImports();
            assertEquals(2, invariants.size());
            assertTrue(invariants.contains(rootModel.getClassInvariant("RootClass::RootInv")));
            assertTrue(invariants.contains(model.getClassInvariant("Person::testInv")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassInvariantsNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of());
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassInvariant> invariants = rootModel.getClassInvariantsIncludingImports();
            assertEquals(1, invariants.size());
            assertFalse(invariants.contains(model.getClassInvariant("Person::testInv")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetAllClassInvariants() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MClassInvariant> invariants = rootModel.allClassInvariants(model.getClass("Person"));
            assertEquals(1, invariants.size());
            assertTrue(invariants.contains(model.getClassInvariant("Person::testInv")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassInvariantWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClassInvariant("Person::testInv"), rootModel.getClassInvariant("Person::testInv"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetClassInvariantWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getClassInvariant("Person::testInv"), rootModel.getClassInvariant("Person::testInv"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void getClassInvariantNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithInvariant();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of());
        try {
            rootModel.addImportedModel(importedModel);
            assertNull(rootModel.getClassInvariant("Person::testInv"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // Pre-/Postconditions
    @Test
    public void testGetPrePostConditionsWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndPrePostCondition();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MPrePostCondition> prePostConditions = importedModel.getPrePostConditions();
            assertEquals(2, prePostConditions.size());
            assertTrue(prePostConditions.containsAll(model.prePostConditions()));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetPrePostConditionsWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithClassAndPrePostCondition();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Person"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MPrePostCondition> prePostConditions = importedModel.getPrePostConditions();
            assertEquals(1, prePostConditions.size());
            MPrePostCondition numEmployeesIsPositive = model.prePostConditions().stream()
                    .filter(p -> p.name().equals("ageIsPositive"))
                    .findFirst().orElse(null);
            assertTrue(prePostConditions.contains(numEmployeesIsPositive));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    // Signals
    @Test
    public void testGetSignalsWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MSignal> signals = rootModel.getSignalsIncludingImports();
            assertEquals(2, signals.size());
            assertTrue(signals.contains(rootModel.getSignal("RootSignal")));
            assertTrue(signals.contains(model.getSignal("Alarm")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetSignalsWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Alarm"));
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MSignal> signals = rootModel.getSignalsIncludingImports();
            assertEquals(2, signals.size());
            assertTrue(signals.contains(rootModel.getSignal("RootSignal")));
            assertTrue(signals.contains(model.getSignal("Alarm")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetSignalsNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of());
        try {
            rootModel.addImportedModel(importedModel);
            Collection<MSignal> signals = rootModel.getSignalsIncludingImports();
            assertEquals(1, signals.size());
            assertFalse(signals.contains(model.getSignal("RootSignal")));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetSignalWithWildcard() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, true, null);
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getSignal("Alarm"), rootModel.getSignal("Alarm"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetSignalWithSymbols() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of("Alarm"));
        try {
            rootModel.addImportedModel(importedModel);
            assertEquals(model.getSignal("Alarm"), rootModel.getSignal("Alarm"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    @Test
    public void testGetSignalNotImported() {
        MModel rootModel = createRootModel();
        MModel model = TestModelUtil.getInstance().createModelWithSignal();
        MImportedModel importedModel = new MImportedModel(model, false, Set.of());
        try {
            rootModel.addImportedModel(importedModel);
            assertNotNull(model.getSignal("Alarm"));
            assertNull(rootModel.getSignal("Alarm"));
        } catch (MInvalidModelException e) {
            throw new Error(e);
        }
    }

    private MModel createRootModel() {
        try {
            UseModelApi api = new UseModelApi("RootModel");

            api.createClass("RootClass", false);
            api.createDataType("RootDataType", false);
            api.createEnumeration("RootEnum", "a", "b", "c");
            api.createAssociation("RootAssociation",
                    "RootClass", "r1", "0..1", MAggregationKind.NONE,
                    "RootClass", "r2", "0..1", MAggregationKind.NONE);
            api.createSignal("RootSignal", false);
            api.createInvariant("RootInv","RootClass", "true", false);

            return api.getModel();
        } catch (UseApiException e) {
            throw new Error(e);
        }
    }

    private MModel createTransitiveImportedModel() {
        try {
            UseModelApi api = new UseModelApi("TransitiveModel");

            api.createClass("TransitiveClass", false);
            api.createDataType("TransitiveDataType", false);
            api.createEnumeration("TransitiveEnum", "a", "b", "c");
            api.createAssociation("TransitiveAssociation",
                    "TransitiveClass", "r1", "0..1", MAggregationKind.NONE,
                    "TransitiveClass", "r2", "0..1", MAggregationKind.NONE);
            api.createSignal("TransitiveSignal", false);

            return api.getModel();
        } catch (UseApiException e) {
            throw new Error(e);
        }
    }

    // What an import brings in (issue 345), seen through a model that USE compiled from files.

    @Test
    public void testClassThatAnImportedOperationCreatesBringsItsInvariants() throws Exception {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib
                class A
                attributes
                  d : E
                operations
                  mk()
                  begin
                    declare c : C;
                    c := new C
                  end
                end
                class C
                attributes
                  m : Integer
                end
                class E
                attributes
                  n : Integer
                end
                constraints
                context C inv cPositive: self.m > 0
                context E inv ePositive: self.n > 0
                """);
        writeModel(dir, "main.use", mainModel("import A from \"lib.use\""));

        assertEquals(List.of("checking invariant (1) `C::cPositive': OK."),
                checkedInvariants(compile(dir, "main.use"), List.of()));
    }

    @Test
    public void testGeneratorRejectsASnapshotThatBreaksAnImportedInvariant() throws Exception {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib
                class A
                attributes
                  n : Integer
                end
                constraints
                context A inv positive: self.n > 0
                """);
        writeModel(dir, "main.use", mainModel("import A from \"lib.use\""));
        writeModel(dir, "make.assl", """
                procedure make()
                var a : A;
                begin
                  a := Create(A);
                  [a].n := Try([Sequence{-1, 5}]);
                end;
                """);
        MSystem system = new MSystem(compile(dir, "main.use"));
        GGeneratorArguments arguments = new GGeneratorArguments();
        arguments.setFilename(dir.resolve("make.assl").toString());
        GGenerator generator = new GGenerator(system);

        generator.startProcedure("make()", arguments);
        generator.acceptResult();

        MObject created = system.state().allObjects().iterator().next();
        assertEquals(IntegerValue.valueOf(5), created.state(system.state()).attributeValue("n"));
    }

    @Test
    public void testInvariantOfAFileReachedByTwoSpellingsOfItsPathIsCheckedOnce() throws Exception {
        Path dir = importFolder();
        Files.createDirectory(dir.resolve("sub"));
        writeDayAndItsTwoImporters(dir, "sub/../day.use", "./day.use");
        writeModel(dir, "main.use", mainModel("import B from \"b.use\"", "import C from \"c.use\""));

        assertEquals(List.of("checking invariant (1) `Day::nPositive': OK."),
                checkedInvariants(compile(dir, "main.use"), List.of()));
    }

    @Test
    public void testInvariantsOfOneNameFromTwoFilesAreBothChecked() throws Exception {
        Path dir = importFolder();
        writeDayAndItsTwoImporters(dir, "day.use", "day.use");
        writeModel(dir, "other.use", """
                model Other
                class Day
                attributes
                  hours : Integer
                end
                class WorkDay < Day
                end
                constraints
                context Day inv nPositive: self.hours > 0
                """);
        writeModel(dir, "main.use", mainModel("import B from \"b.use\"", "import C from \"c.use\"",
                "import WorkDay from \"other.use\""));
        MModel model = compile(dir, "main.use");
        List<String> both = List.of("checking invariant (1) `Day::nPositive': OK.",
                "checking invariant (2) `Day::nPositive': OK.");

        assertEquals(both, checkedInvariants(model, List.of()));
        assertEquals(both, checkedInvariants(model, List.of("Day::nPositive")));
    }

    @Test
    public void testWildcardImportBringsInEveryConstantAndAssume() throws Exception {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib
                constants
                  Max : Integer
                  Unused : Integer
                class A
                end
                assume maxPositive: Max > 0
                assume unusedPositive: Unused > 0
                """);
        writeModel(dir, "main.use", mainModel("import * from \"lib.use\""));
        MModel model = compile(dir, "main.use");

        assertEquals(Set.of("Max", "Unused"), model.constants().keySet());
        Map<String, Value> values = Map.of("Max", IntegerValue.valueOf(1), "Unused", IntegerValue.valueOf(0));
        MSystemException refused = assertThrows(MSystemException.class,
                () -> new MSystem(model).setConstantValues(values));
        assertEquals("Assumption `Lib#unusedPositive' is false: (Unused > 0)", refused.getMessage());
    }

    @Test
    public void testConstantIsBroughtInFromEveryPlaceThatReadsIt() throws Exception {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib

                constants
                  KInit : Integer
                  KDerived : Integer
                  KQuery : Integer
                  KAssign : Integer
                  KIf : Integer
                  KWhile : Integer
                  KFor : Integer
                  KArgument : Integer
                  KAssert : Integer
                  KAwait : Integer
                  KWith : Integer
                  KEither : Integer
                  KLabel : Integer
                  KInsert : Integer
                  KDelete : Integer
                  KQualifier : Integer
                  KCast : Integer
                  KTuple : Integer
                  KIterate : Integer
                  KPre : Integer
                  KPost : Integer
                  KInvariant : Integer
                  KDerivedEnd : Integer
                  KState : Integer
                  KGuard : Integer
                  KAfter : Integer
                  KDataOperation : Integer
                  KDataPre : Integer
                  KUnused : Integer

                dataType Dt
                operations
                  Dt(v : Integer)
                  twice() : Integer = self.v + KDataOperation
                  pre small: self.v < KDataPre
                end

                class A
                attributes
                  n : Integer init: KInit
                  d : Integer derived = self.n + KDerived
                operations
                  query() : Integer = self.n + KQuery
                  assign()
                  begin
                    self.n := KAssign
                  end
                  branch()
                  begin
                    if self.n > KIf then self.n := 0 end
                  end
                  loop()
                  begin
                    while self.n < KWhile do self.n := self.n + 1 end
                  end
                  each()
                  begin
                    for i in Sequence{1..KFor} do self.n := i end
                  end
                  setN(v : Integer)
                  begin
                    self.n := v
                  end
                  call()
                  begin
                    self.setN(KArgument)
                  end
                  guardN()
                  begin
                    assert self.n < KAssert
                  end
                  hold()
                  begin
                    await self.n < KAwait
                  end
                  pick()
                  begin
                    with x in Set{KWith} do self.n := x end
                  end
                  choose()
                  begin
                    either self.n := KEither | self.n := 0 end
                  end
                  marked()
                  begin
                    label L: self.n := KLabel
                  end
                  link(b : B)
                  begin
                    insert (self{KInsert}, b) into Q
                  end
                  unlink(b : B)
                  begin
                    delete (self{KDelete}, b) from Q
                  end
                  byKey() : Set(B) = self.bs[KQualifier]
                  cast() : Integer = KCast.oclAsType(Integer)
                  part() : Integer = Tuple{p = KTuple}.p
                  sum() : Integer = Sequence{1}->iterate(x; acc : Integer = KIterate | acc + x)
                  step()
                  begin
                    self.n := 1
                  end
                  pre ready: self.n > KPre
                  post done: self.n > KPost
                statemachines
                  psm Life
                  states
                    s0 : initial
                    s1 [self.n > KState]
                  transitions
                    s0 -> s1 { create }
                    s1 -> s1 { [self.n > KGuard] step() [self.n > KAfter] }
                  end
                end

                class B
                attributes
                  m : Integer
                end

                class U
                attributes
                  n : Integer
                end

                association Q between
                  A[*] role as qualifier (k : Integer)
                  B[*] role bs
                end

                association T between
                  A[*] role ta
                  B[*] role all derived = B.allInstances()->select(b | b.m > KDerivedEnd)
                end

                constraints
                context A inv underN: self.n < KInvariant
                context U inv few: self.n < KUnused
                """);
        writeModel(dir, "main.use", mainModel("import {A, B, Dt, Q, T} from \"lib.use\""));

        assertEquals(new TreeSet<>(Set.of("KInit", "KDerived", "KQuery", "KAssign", "KIf", "KWhile", "KFor",
                        "KArgument", "KAssert", "KAwait", "KWith", "KEither", "KLabel", "KInsert", "KDelete",
                        "KQualifier", "KCast", "KTuple", "KIterate", "KPre", "KPost", "KInvariant", "KDerivedEnd",
                        "KState", "KGuard", "KAfter", "KDataOperation", "KDataPre")),
                new TreeSet<>(compile(dir, "main.use").constants().keySet()));
    }

    @Test
    public void testClassThatAnImportedOperationCreatesBringsItsConstants() throws Exception {
        Path dir = importFolder();
        writeModel(dir, "lib.use", """
                model Lib
                constants
                  KInvariant : Integer
                  KInit : Integer
                  KOfAttributeType : Integer
                class A
                attributes
                  d : E
                operations
                  mk()
                  begin
                    declare c : C;
                    c := new C
                  end
                end
                class C
                attributes
                  m : Integer
                  k : Integer init: KInit
                end
                class E
                attributes
                  n : Integer
                end
                constraints
                context C inv small: self.m < KInvariant
                context E inv few: self.n < KOfAttributeType
                """);
        writeModel(dir, "main.use", mainModel("import A from \"lib.use\""));

        assertEquals(new TreeSet<>(Set.of("KInit", "KInvariant")),
                new TreeSet<>(compile(dir, "main.use").constants().keySet()));
    }

    @Test
    public void testAbsolutePathCountsAsTheSameFile() throws Exception {
        Path dir = importFolder();
        writeDayAndItsTwoImporters(dir, "day.use", dir.resolve("day.use").toString());
        writeModel(dir, "main.use", mainModel("import B from \"b.use\"", "import C from \"c.use\""));

        assertEquals(List.of("checking invariant (1) `Day::nPositive': OK."),
                checkedInvariants(compile(dir, "main.use"), List.of()));
    }

    @Test
    public void testSymbolicLinkCountsAsAnotherFile() throws Exception {
        Path dir = importFolder();
        writeDayAndItsTwoImporters(dir, "day.use", "link.use");
        Files.createSymbolicLink(dir.resolve("link.use"), dir.resolve("day.use")).toFile().deleteOnExit();
        writeModel(dir, "main.use", mainModel("import B from \"b.use\"", "import C from \"c.use\""));

        assertEquals(List.of("checking invariant (1) `Day::nPositive': OK.",
                        "checking invariant (2) `Day::nPositive': OK."),
                checkedInvariants(compile(dir, "main.use"), List.of()));
    }

    private static Path importFolder() throws IOException {
        Path dir = Files.createTempDirectory("use-imports-");
        dir.toFile().deleteOnExit();
        return dir;
    }

    private static void writeModel(Path dir, String fileName, String text) throws IOException {
        Files.writeString(dir.resolve(fileName), text).toFile().deleteOnExit();
    }

    private static String mainModel(String... imports) {
        return String.join("\n", imports) + "\nmodel Main\nclass Z\nend\n";
    }

    /** The model day.use with one invariant, and the models b.use and c.use that each import its class. */
    private static void writeDayAndItsTwoImporters(Path dir, String pathInB, String pathInC) throws IOException {
        writeModel(dir, "day.use", """
                model Days
                class Day
                attributes
                  n : Integer
                end
                constraints
                context Day inv nPositive: self.n > 0
                """);
        writeModel(dir, "b.use", "import Day from \"" + pathInB + "\"\nmodel Lb\nclass B\nend\n");
        writeModel(dir, "c.use", "import Day from \"" + pathInC + "\"\nmodel Lc\nclass C\nend\n");
    }

    private static MModel compile(Path dir, String fileName) throws IOException {
        StringWriter messages = new StringWriter();
        Path file = dir.resolve(fileName);
        try (InputStream in = Files.newInputStream(file)) {
            MModel model = USECompiler.compileSpecification(in, fileName, file.toUri(),
                    new PrintWriter(messages, true), new ModelFactory());
            assertNotNull(model, messages::toString);
            return model;
        }
    }

    /** The lines of `check' that report an invariant, on a state without objects. */
    private static List<String> checkedInvariants(MModel model, List<String> names) {
        StringWriter report = new StringWriter();
        new MSystem(model).state().check(new PrintWriter(report, true), false, false, true, names);
        return report.toString().lines().filter(line -> line.startsWith("checking invariant (")).toList();
    }

    private MModel createModelWithImportedAssociationEnd() {
        MModel model = TestModelUtil.getInstance().createModelWithClassAndAssocs();
        MModel transitiveModel = createTransitiveImportedModel();
        try {
            model.addImportedModel(new MImportedModel(transitiveModel, true, null));
            MAssociation association = new MAssociationImpl("TransitiveEnds");
            association.addAssociationEnd(new MAssociationEnd(model.getClass("Person"),
                    "a1", new MMultiplicity(0, 1), MAggregationKind.NONE, false, null));
            association.addAssociationEnd(new MAssociationEnd(model.getClass("TransitiveClass"),
                    "a2", new MMultiplicity(0, 1), MAggregationKind.NONE, false, null));
            model.addAssociation(association);
        } catch (MInvalidModelException e) {
            throw new RuntimeException(e);
        }
        return model;
    }
}
