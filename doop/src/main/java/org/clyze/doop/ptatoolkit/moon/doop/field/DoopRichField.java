package org.clyze.doop.ptatoolkit.moon.doop.field;

import org.clyze.doop.ptatoolkit.doop.basic.DoopField;
import org.clyze.doop.ptatoolkit.pta.basic.Type;

public class DoopRichField extends DoopField {

    private final Type declaringClassType;

    private final Type type;

    public DoopRichField(String sig, int id, Type declaringClassType, Type type) {
        super(sig, id);
        this.declaringClassType = declaringClassType;
        this.type = type;
    }

    public Type getDeclaringClassType() {
        return declaringClassType;
    }

    public Type getType() {
        return type;
    }
}
