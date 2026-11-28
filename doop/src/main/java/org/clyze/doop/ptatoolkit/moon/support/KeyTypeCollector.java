package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.doop.factory.TypeFactory;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopClassType;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopInterfaceType;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class KeyTypeCollector {

    private final Type OBJECT_TYPE;
    private final Set<Type> polyTypes = new HashSet<>();
    private final FieldRecorder fieldRecorder;
    private final DoopPointsToAnalysisForMoon pta;
    private final TypeSystem typeSystem;

    public KeyTypeCollector(FieldRecorder fieldRecorder, DoopPointsToAnalysisForMoon pta,
                            TypeSystem typeSystem) {
        this.fieldRecorder = fieldRecorder;
        OBJECT_TYPE = typeSystem.getObjtype();
        this.pta = pta;
        this.typeSystem = typeSystem;
    }

    private boolean isPolyType(Type type) {
        if (type.equals(OBJECT_TYPE)) {
            return true;
        }

        if (type instanceof DoopInterfaceType) return true;
        if (type instanceof DoopClassType) {
            DoopClassType classType = (DoopClassType) type;
            return classType.isAbstract() || classType.getShortName().toLowerCase().startsWith("abstract");
        }

        return false;
    }

    public boolean isConcernedType(Type type) {
        if (type instanceof DoopArrayType) {
            DoopArrayType arrayType = (DoopArrayType) type;
            type = arrayType.getElementType();
        }
        return isPolyType(type) || this.polyTypes.contains(type);
    }


    private Set<Field> fieldsOf(Obj node) {
        return fieldRecorder.objToFields.get(node);
    }

    private Set<Field> fieldsOf(Type type) {
        if (TypeSystem.isClassOrInterfaceType(type)) {
            if (!fieldRecorder.typeToFields.containsKey(type)) {
                for (Obj heap : fieldRecorder.objToFields.keySet()) {
                    if (typeSystem.isSubType(heap.getType(), type)) {
                        for (Field field : fieldRecorder.objToFields.get(heap)) {
                            if (!field.equals(pta.getArrayIndex())) {
                                Type declType = ((DoopRichField) field).getDeclaringClassType();
                                if (typeSystem.isSubType(type, declType)) {
                                    fieldRecorder.typeToFields.put(type, field);
                                }
                            } else {
                                fieldRecorder.typeToFields.put(type, field);
                            }
                        }
                    }
                }
                if (!fieldRecorder.typeToFields.containsKey(type)) {
                    fieldRecorder.typeToFields.putAll(type, Collections.emptySet());
                }
            }
            return fieldRecorder.typeToFields.get(type);
        } else {
            return Collections.emptySet();
        }
    }

    public void run(Collection<Obj> allObjs) {
        Set<Type> types = new HashSet<>();
        for (Obj heap : allObjs) {

            if (pta.methodOf(heap) == null) continue;
            Type type = heap.getType();
            if (type instanceof DoopArrayType) {
                DoopArrayType arrayType = (DoopArrayType) type;
                Type et = arrayType.getElementType();
                if (isPolyType(et)) {
                    polyTypes.add(et);
                } else {
                    types.add(et);
                }
            } else {
                for (Field field : fieldsOf(heap)) {
                    Type ft = ((DoopRichField) field).getType();
                    if (ft instanceof DoopArrayType) {
                        DoopArrayType fat = (DoopArrayType) ft;
                        ft = fat.getElementType();
                    }
                    if (isPolyType(ft)) {
                        polyTypes.add(ft);
                        polyTypes.add(type);
                    } else {
                        types.add(type);
                        types.add(ft);
                    }
                }
            }
        }
        boolean continueUpdating = true;
        while (continueUpdating) {
            continueUpdating = false;
            for (Type type : types) {
                for (Field field : fieldsOf(type)) {
                    Type ft = ((DoopRichField) field).getType();
                    if (isConcernedType(ft)) {
                        if (polyTypes.add(type)) {
                            continueUpdating = true;
                        }
                    }
                }
            }
        }
    }
}
