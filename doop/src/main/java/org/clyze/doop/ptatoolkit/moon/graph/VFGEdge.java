package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Variable;

public interface VFGEdge {
    VFGNode src();
    VFGNode tgt();
    FlowKind kind();
}
