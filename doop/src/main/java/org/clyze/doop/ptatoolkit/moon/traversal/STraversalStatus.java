package org.clyze.doop.ptatoolkit.moon.traversal;

import org.clyze.doop.ptatoolkit.moon.graph.FlowKind;
import org.clyze.doop.ptatoolkit.moon.graph.VFGNode;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.pta.basic.Method;

import java.util.*;

public class STraversalStatus {
    public VFGNode pointer;
    public int allocatorLevel;
    public int callStackLevel;
    private Stack<Method> staticCallStack;
    private Map<FlowKind, Integer> visitedFlowKinds;
    public boolean needCheckFieldRelationWhenMeetNew = true;
    public STraversalStatus(VFGNode pointer, int allocatorLevel, int callStackLevel, VFGNode returnedVarOfStaticMethod,
                            STraversalStatus predTrace, FlowKind flowKind, Method methodOfReturnedPtr) {
        this(pointer, allocatorLevel, callStackLevel, predTrace, flowKind);
        if(returnedVarOfStaticMethod instanceof VFGVarNode){
            if(staticCallStack == null){
                staticCallStack = new Stack<>();
            }
            if (methodOfReturnedPtr == null) throw new RuntimeException("Method of returnedVarOfStaticMethod is null");
            staticCallStack.push(methodOfReturnedPtr);
        }
    }


    public STraversalStatus(VFGNode pointer, int allocatorLevel, int callStackLevel,
                            STraversalStatus predTrace, FlowKind flowKind) {
        this(pointer, allocatorLevel, callStackLevel);
        if(this.visitedFlowKinds == null){
            visitedFlowKinds = new HashMap<>();
        }
        if(predTrace.visitedFlowKinds != null && !predTrace.visitedFlowKinds.isEmpty()){
            this.visitedFlowKinds.putAll(predTrace.visitedFlowKinds);
        }
        int i = this.visitedFlowKinds.computeIfAbsent(flowKind, __ -> 0);
        i += 1;
        this.visitedFlowKinds.put(flowKind, i);
        if(predTrace.staticCallStack != null && !predTrace.staticCallStack.isEmpty()){
            if(staticCallStack == null){
                staticCallStack = new Stack<>();
            }
            staticCallStack.addAll(predTrace.staticCallStack);
        }

        this.needCheckFieldRelationWhenMeetNew = predTrace.needCheckFieldRelationWhenMeetNew;
    }

    public STraversalStatus(VFGNode pointer, int allocatorLevel, int callStackLevel) {
        this.pointer = pointer;
        this.allocatorLevel = allocatorLevel;
        this.callStackLevel = callStackLevel;
    }

    public Method getStaticCallStackTop(){
        if(staticCallStack != null && !staticCallStack.isEmpty()){
            return staticCallStack.peek();
        }
        return null;
    }

    public int getVisitedFlowCounter(FlowKind flowKind){
        if(this.visitedFlowKinds == null) return 0;
        return this.visitedFlowKinds.getOrDefault(flowKind, 0);
    }


    @Override
    public int hashCode() {
        return Objects.hash(pointer, callStackLevel, allocatorLevel);
    }

    @Override
    public boolean equals(Object o) {
        if(o instanceof STraversalStatus){
            STraversalStatus other = (STraversalStatus) o;
            if(o == this) return true;
            return this.pointer.equals(other.pointer) &&
                    this.allocatorLevel == other.allocatorLevel &&
                    this.callStackLevel == other.callStackLevel;
        }else {
            return false;
        }
    }
}
