package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;

import java.util.Objects;

public class VFGInstanceFieldNode implements VFGNode{
    private final Obj base;
    private final Field field;

    public VFGInstanceFieldNode(Obj base, Field field) {
        this.base = base;
        this.field = field;
    }

    public Obj getBase() {
        return base;
    }

    public Field getField() {
        return field;
    }

    @Override
    public int hashCode() {
        return Objects.hash(base, field);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (! (other instanceof VFGInstanceFieldNode)) {
            return false;
        }
        VFGInstanceFieldNode anoNode = (VFGInstanceFieldNode) other;
        return base.equals(anoNode.base) &&
                field.equals(anoNode.field);
    }

    @Override
    public String toString() {
        return "InstanceFieldNode: [" + base + "] " + field;
    }

}
