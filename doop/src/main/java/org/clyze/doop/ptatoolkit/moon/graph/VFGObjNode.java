package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Obj;

public class VFGObjNode implements VFGNode {
    private final Obj obj;

    public VFGObjNode(Obj obj) {
        this.obj = obj;
    }

    public Obj getObj() {
        return obj;
    }

    @Override
    public String toString() {
        return "VFGObjNode[" + obj + "]";
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        VFGObjNode that = (VFGObjNode) obj;
        return this.obj.equals(that.obj);
    }
}
