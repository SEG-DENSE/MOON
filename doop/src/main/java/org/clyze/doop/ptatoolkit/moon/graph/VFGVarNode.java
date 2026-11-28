package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;


public class VFGVarNode implements VFGNode{
    private final Variable var;
    private Set<VFGVarNode> thisAliases = Collections.emptySet();
    public VFGVarNode(Variable variable){
        this.var = variable;
    }

    public Variable getVar() {
        return var;
    }

    public void setThisAliases(Set<VFGVarNode> thisAliases) {
        this.thisAliases = new HashSet<>(thisAliases);
    }

    public Set<VFGVarNode> getThisAliases() {
        return thisAliases;
    }

    @Override
    public int hashCode() {
        return var.hashCode();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (! (other instanceof VFGVarNode)) {
            return false;
        }
        VFGVarNode anoNode = (VFGVarNode) other;
        return var.equals(anoNode.var);
    }

    @Override
    public String toString() {
        return "VarNode: <" + var + ">";
    }



}
