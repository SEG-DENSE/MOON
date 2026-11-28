package org.clyze.doop.ptatoolkit.moon.doop.field;

import org.clyze.doop.ptatoolkit.doop.DataBase;
import org.clyze.doop.ptatoolkit.doop.Query;
import org.clyze.doop.ptatoolkit.doop.basic.DoopField;
import org.clyze.doop.ptatoolkit.doop.factory.ElementFactory;
import org.clyze.doop.ptatoolkit.doop.factory.FieldFactory;
import org.clyze.doop.ptatoolkit.doop.factory.TypeFactory;
import org.clyze.doop.ptatoolkit.pta.basic.Type;

import java.util.HashMap;
import java.util.Map;

public class RichFieldFactory extends ElementFactory<DoopRichField> {


    private final Map<String, Type> fieldToDeclType = new HashMap<>();
    private final Map<String, Type> fieldToType = new HashMap<>();
    private final Type objType;
    public RichFieldFactory(TypeFactory typeFactory, DataBase db){

        objType = typeFactory.get("java.lang.Object");
        db.query(Query.FIELD_DECLARING_TYPE).forEachRemaining(list -> {
            String fieldName = list.get(0);
            String declTypeName = list.get(1);
            fieldToDeclType.put(fieldName, typeFactory.get(declTypeName));
        });

        db.query(Query.FIELD_TYPE).forEachRemaining(list -> {
            String fieldName = list.get(0);
            String type = list.get(1);
            fieldToType.put(fieldName, typeFactory.get(type));
        });

    }
    @Override
    protected DoopRichField createElement(String name) {
        Type declType = fieldToDeclType.get(name);
        Type type = fieldToType.get(name);
        if (declType == null) declType = objType;
        if (type == null) type = objType;
        return new DoopRichField(name, ++count, declType, type);
    }
}
