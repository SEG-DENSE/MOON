package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Field;

public class VFGStaticFieldNode implements VFGNode{
    private final Field field;

    public VFGStaticFieldNode(Field field) {
        this.field = field;
    }

    public Field getField() {
        return field;
    }

    @Override
    public int hashCode() {
        return field.hashCode();
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        VFGStaticFieldNode other = (VFGStaticFieldNode) obj;
        return field.equals(other.field);
    }


    @Override
    public String toString() {
        return "StaticFieldNode[" + field + "]";
    }
}
