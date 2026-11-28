package org.clyze.doop.ptatoolkit.moon.doop.type;

import org.clyze.doop.ptatoolkit.doop.DataBase;
import org.clyze.doop.ptatoolkit.doop.Query;
import org.clyze.doop.ptatoolkit.doop.basic.DoopType;
import org.clyze.doop.ptatoolkit.doop.factory.TypeFactory;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;

public class TypeSystem {



    private final Type OBJECT;
    private final Type CLONEABLE;
    private final Type SERIALIZABLE;
    private final MultiMap<Type, Type> concernedSuperToTransitiveSubTypes = new MultiHashMap<>();
    public TypeSystem(TypeFactory typeFactory, DataBase db) {
        OBJECT = typeFactory.get("java.lang.Object");
        CLONEABLE = typeFactory.get("java.lang.Cloneable");
        SERIALIZABLE = typeFactory.get("java.io.Serializable");


        /**
         * ConcernedSubtypeOf(?subtype, ?type) :-
         *     basic.SubtypeOfDifferent(?subtype, ?type),
         *     ?type != "java.lang.Object",
         *     !isNullType(?subtype).
         */
        db.query(Query.CONCERNED_SUBTYPE_OF).forEachRemaining(list -> {
            String subTypeName = list.get(0);
            String superTypeName = list.get(1);
            Type subType = typeFactory.get(subTypeName);
            Type superType = typeFactory.get(superTypeName);
            concernedSuperToTransitiveSubTypes.put(superType, subType);
        });
    }

    public Type getObjtype() {
        return OBJECT;
    }

    public boolean isSubType(Type subtype, Type supertype) {
        if (subtype.equals(supertype)) {
            return true;
        }

        if (subtype instanceof DoopNullType)
            return isReferenceType(supertype);

        if (isClassOrInterfaceType(subtype)) {
            if (isClassOrInterfaceType(supertype)) {
                return isSubClass(supertype, subtype);

            }
        }

        if (subtype instanceof DoopArrayType ) {
             DoopArrayType subArray = (DoopArrayType) subtype;
            if (isClassOrInterfaceType(supertype)) {
                return supertype == OBJECT ||
                        supertype == CLONEABLE ||
                        supertype == SERIALIZABLE;
            }
            else if (supertype instanceof DoopArrayType) {
                DoopArrayType superArray = (DoopArrayType) supertype;
                Type superBase = superArray.getElementType();
                Type subBase = subArray.getElementType();
                if (superArray.getDim() == subArray.getDim()) {
                    if (subBase.equals(superBase)) {
                        return true;
                    } else if ( isClassOrInterfaceType(superBase) &&
                             isClassOrInterfaceType(subBase)) {
                        return isSubClass(superBase, subBase);
                    }
                } else if (superArray.getDim() < subArray.getDim()) {
                    return superBase == OBJECT ||
                            superBase == CLONEABLE ||
                            superBase == SERIALIZABLE;
                }
            }
        }



        return false;
    }

    private boolean isSubClass(Type supertype, Type subtype) {
        if (subtype.equals(supertype)) {
            return true;
        }
        if (supertype.equals(OBJECT))
            return true;

        return concernedSuperToTransitiveSubTypes.contains(supertype, subtype);
    }

    public static boolean isReferenceType(Type type) {
        return type instanceof DoopClassType || type instanceof DoopInterfaceType || type instanceof DoopArrayType;
    }

    public static boolean isClassOrInterfaceType(Type type) {
        return type instanceof DoopClassType || type instanceof DoopInterfaceType;
    }



    public static boolean isConcernedType(Type type){
        // is class type of array of class type.
        if (type instanceof DoopPrimitiveType || type instanceof DoopNullType)
            return false;
        if (type instanceof DoopClassType || type instanceof DoopInterfaceType)
            return true;
        if (type instanceof DoopArrayType) {
            DoopArrayType arrayType = (DoopArrayType) type;
            Type elementType = arrayType.getElementType();
            return isConcernedType(elementType);
        }
        return false;
    }



    public static boolean isConcernedType(Obj obj) {
        return isConcernedType(obj.getType());
    }

    public static boolean isReferenceType(Obj obj) {
        return isReferenceType(obj.getType());
    }
}
