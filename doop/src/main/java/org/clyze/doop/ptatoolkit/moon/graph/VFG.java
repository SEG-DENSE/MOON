package org.clyze.doop.ptatoolkit.moon.graph;


import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;


import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class VFG {

    private final Set<Variable> thisVars = ConcurrentHashMap.newKeySet();

    private final MultiMap<VFGNode, VFGEdge> outEdges = new ConcurrentMultiMap<>();
    private final MultiMap<VFGNode, VFGEdge> inEdges = new ConcurrentMultiMap<>();


    private final Set<VFGVarNode> containerVars = ConcurrentHashMap.newKeySet();

    private final Set<Method> inlineCallers = ConcurrentHashMap.newKeySet();

    public void addFieldFlowEdge(FlowKind flowKind, VFGNode src, VFGNode tgt, Field field) {
        if(flowKind == FlowKind.FIELD_LOAD){
            containerVars.add((VFGVarNode) src);
        }else if(flowKind == FlowKind.FIELD_STORE){
            containerVars.add((VFGVarNode) tgt);
        }else{
            throw new RuntimeException("Unexpected flow kind: " + flowKind);
        }
        VFGFieldEdge edge = new VFGFieldEdge(src, tgt, flowKind, field);
        outEdges.put(src, edge);
        inEdges.put(tgt, edge);
    }

    public void addSimpleFlowEdge(FlowKind flowKind, VFGNode src, VFGNode tgt) {
        if(flowKind == FlowKind.CALL_LOAD) {
            containerVars.add((VFGVarNode) src);
        } else if (flowKind == FlowKind.CALL_STORE) {
            containerVars.add((VFGVarNode) tgt);
        }
        VFGNormalEdge edge = new VFGNormalEdge(src, tgt, flowKind);
        outEdges.put(src, edge);
        inEdges.put(tgt, edge);
    }

    public void recordThisVar(Variable thisVar){
        thisVars.add(thisVar);
    }

    public Set<Variable> getThisVars() {
        return thisVars;
    }

    public Set<VFGEdge> getPredsOf(VFGNode node){
        return inEdges.get(node);
    }

    public Set<VFGEdge> getSuccsOf(VFGNode node){
        return outEdges.get(node);
    }

    public Set<VFGNode> getNodes(){
        Set<VFGNode> ret = new HashSet<>();
        ret.addAll(inEdges.keySet());
        ret.addAll(outEdges.keySet());
        return ret;
    }

    public boolean hasEdge(VFGNode src, VFGNode tgt, FlowKind flowKind){
        for(VFGEdge edge : outEdges.get(src)){
            if(edge.tgt().equals(tgt) && edge.kind().equals(flowKind)){
                return true;
            }
        }
        return false;

    }

    public Set<VFGVarNode> getContainerVars() {
        return containerVars;
    }

    public void recordInlineMethod(Method callee, Method caller){
        inlineCallers.add(caller);
    }

    public Set<Method> getInlineCallers() {
        return inlineCallers;
    }
}

