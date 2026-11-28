package org.clyze.doop.ptatoolkit.moon.objcollection;

import org.clyze.doop.ptatoolkit.moon.graph.VFGNode;


import java.util.*;

public class CheckTrace {

    private final VFGNode node;
    private final CheckStatus state;

    public CheckTrace(VFGNode node, CheckStatus state) {
        this.node = node;
        this.state = state;
    }

    public VFGNode getNode() {
        return node;
    }

    public CheckStatus getState() {
        return state;
    }
    @Override
    public int hashCode() {
        return Objects.hash(node, state);
    }

    @Override
    public boolean equals(Object o) {
        if(o instanceof CheckTrace){
            CheckTrace other = (CheckTrace) o;
            if(o == this) return true;
            return this.node.equals(other.node) && this.state.equals(other.state);
        }
        return false;
    }

}
