package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Field;

import java.util.Objects;

public class VFGFieldEdge implements VFGEdge {

    private final VFGNode src;
    private final VFGNode tgt;
    private final FlowKind kind;
    private final Field field;

    public VFGFieldEdge(VFGNode src, VFGNode tgt, FlowKind kind, Field field) {
        this.src = src;
        this.tgt = tgt;
        this.kind = kind;
        this.field = field;
    }

    @Override
    public VFGNode src() {
        return src;
    }

    @Override
    public VFGNode tgt() {
        return tgt;
    }

    @Override
    public FlowKind kind() {
        return kind;
    }

    public Field field() {
        return field;
    }

    @Override
    public int hashCode() {
        return Objects.hash(src, tgt, kind, field);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        VFGFieldEdge that = (VFGFieldEdge) o;
        return Objects.equals(src, that.src) && Objects.equals(tgt, that.tgt)
                && kind == that.kind && Objects.equals(field, that.field);
    }
}