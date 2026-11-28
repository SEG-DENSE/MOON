package org.clyze.doop.ptatoolkit.moon.graph;

import java.util.Objects;

public class VFGNormalEdge implements VFGEdge {

    private final VFGNode src;
    private final VFGNode tgt;
    private final FlowKind kind;

    public VFGNormalEdge(VFGNode src, VFGNode tgt, FlowKind kind) {
        this.src = src;
        this.tgt = tgt;
        this.kind = kind;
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

    @Override
    public int hashCode() {
        return Objects.hash(src, tgt, kind);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        VFGNormalEdge that = (VFGNormalEdge) o;
        return Objects.equals(src, that.src) && Objects.equals(tgt, that.tgt)
                && kind == that.kind;
    }
}