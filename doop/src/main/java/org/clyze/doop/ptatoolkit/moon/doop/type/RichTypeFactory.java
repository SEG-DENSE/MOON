package org.clyze.doop.ptatoolkit.moon.doop.type;

import org.clyze.doop.ptatoolkit.doop.DataBase;
import org.clyze.doop.ptatoolkit.doop.Query;
import org.clyze.doop.ptatoolkit.doop.basic.DoopType;
import org.clyze.doop.ptatoolkit.doop.factory.TypeFactory;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.ptatoolkit.util.Pair;
import org.clyze.doop.ptatoolkit.moon.Options;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class RichTypeFactory extends TypeFactory {

    private enum MetaType {
        PRIMITIVE,
        NULL,
        ARRAY,
        CLASS,
        INTERFACE
    }

    private final Map<String, MetaType> typeToMetaTypes = new ConcurrentHashMap<>();
    private final Set<String> abstractClassTypes = new HashSet<>();

    private void loadTypes(DataBase db, Query query, MetaType metaType) {
        db.query(query).forEachRemaining(list -> {
            String type = list.get(0);
            if (typeToMetaTypes.containsKey(type)) {
                if (!typeToMetaTypes.get(type).equals(metaType)) {
                    System.err.println("Type " + type + " is classified as both " + typeToMetaTypes.get(type) + " and " + metaType);
                }
            } else
                typeToMetaTypes.put(type, metaType);
        });

    }

    public RichTypeFactory(DataBase db) {
        List<Pair<Query, MetaType>> concernedTypes = Arrays.asList(
                Pair.of(Query.IS_PRIMITIVE_TYPE, MetaType.PRIMITIVE),
                Pair.of(Query.IS_NULL_TYPE, MetaType.NULL),
                Pair.of(Query.IS_ARRAY_TYPE, MetaType.ARRAY),
                Pair.of(Query.IS_CLASS_TYPE, MetaType.CLASS),
                Pair.of(Query.IS_INTERFACE_TYPE, MetaType.INTERFACE)
        );

        db.query(Query.CLASS_MODIFIER).forEachRemaining(list -> {
            String modifier = list.get(0);
            String classType = list.get(1);
            if (modifier.equals("abstract")) {
                abstractClassTypes.add(classType);
            }
        });

        concernedTypes.parallelStream().forEach((pair) ->
                loadTypes(db, pair.getFirst(), pair.getSecond()));
    }


    @Override
    protected Type createElement(String name) {
        MetaType metaType = typeToMetaTypes.get(name);
        if (metaType == null) {
            if (Options.isDebug)
            System.err.println("Unknown type: " + name);
            // <class xxx> as a special Type
            return new DoopType(name, ++count);
        }

        if (metaType == MetaType.PRIMITIVE) {
            return new DoopPrimitiveType(name, ++count);
        } else if (metaType == MetaType.NULL) {
            return new DoopNullType(name, ++count);
        } else if (metaType == MetaType.ARRAY) {
            // delete all the trailing "[]" to get the element type name, note that it is possible to have multi-dimensional array, e.g., int[][], so we need to delete all the trailing "[]"
            int dim = 0;
            String elementTypeName = name;
            while (elementTypeName.endsWith("[]")) {
                dim++;
                elementTypeName = elementTypeName.substring(0, elementTypeName.length() - 2);
            }
            if (elementTypeName.equals(name)) throw new RuntimeException("Invalid array type name: " + name);

            DoopType elementType = (DoopType) this.get(elementTypeName);
            return new DoopArrayType(name, ++count, elementType, dim);
        } else if (metaType == MetaType.CLASS) {
            return new DoopClassType(name, ++count, abstractClassTypes.contains(name));
        } else if (metaType == MetaType.INTERFACE) {
            return new DoopInterfaceType(name, ++count);
        } else {
            throw new RuntimeException("Unknown meta type: " + metaType);
        }
    }
}
