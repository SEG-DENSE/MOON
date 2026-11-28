package org.clyze.doop.ptatoolkit.moon.doop.type;

import org.clyze.doop.ptatoolkit.doop.basic.DoopType;

public class DoopArrayType extends DoopType {
    private final DoopType elementType;
    private final int dim;
    public DoopArrayType(String typeName, int id, DoopType elementType, int dim) {
        super(typeName, id);
        this.elementType = elementType;
        this.dim = dim;
    }

    public DoopType getElementType() {
        return elementType;
    }

    public int getDim() {
        return dim;
    }
}
