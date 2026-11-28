package org.clyze.doop.ptatoolkit.moon.objcollection;


import org.checkerframework.checker.units.qual.C;
import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceMethod;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.moon.support.FieldFlowRecorder;
import org.clyze.doop.ptatoolkit.moon.support.KeyTypeCollector;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.support.VFGNodeFactory;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.*;

public class PartialChecker {
    private static final int fieldTypeThreshold = 3;
    private final VFG VFGForObj;
    private final KeyTypeCollector keyTypeCollector;
    private final FieldFlowRecorder fieldFlowRecorder;
    private final MultiMap<Method, Obj> methodToInvokeObjs;
    private final DoopPointsToAnalysisForMoon pta;
    private final VFGNodeFactory vfgNodeFactory;
    public PartialChecker(MoonDataConstructor.MoonDataStructure moonData){
        this.keyTypeCollector = moonData.keyTypeCollector();
        this.fieldFlowRecorder = moonData.fieldFlowRecorder();
        this.VFGForObj = moonData.vfgForObj();
        this.methodToInvokeObjs = moonData.mthToRecvObj();
        this.pta = moonData.pta();
        this.vfgNodeFactory = moonData.vfgNodeFactory();
    }


    public boolean check(Obj obj, boolean metParamWhenAllocated){
        Method inMethod = pta.methodOf(obj);
        if(inMethod == null) return false;

        if(canReturnOut(obj)){
            if(metParamWhenAllocated || inMethod.isStatic() || obj.getType() instanceof DoopArrayType){
                return true;
            }
        }

        if (inMethod.isStatic()) return false;

        DoopInstanceMethod instanceMethod = (DoopInstanceMethod) inMethod;
        VFGVarNode thisVar = vfgNodeFactory.getVarNode(instanceMethod.getThis());

        Set<Method> traversalMethods = new HashSet<>();
        Set<VFGNode> thisAlias = getAliasOf(thisVar, traversalMethods);

        Deque<CheckTrace> stack = new ArrayDeque<>();
        Set<CheckTrace> visited = new HashSet<>();
        stack.push(new CheckTrace(vfgNodeFactory.getObjNode(obj), CheckStatus.Allocation));

        Set<Type> fieldTypes = new HashSet<>();
        while(!stack.isEmpty()){
            CheckTrace crtTrace = stack.pop();
            if(visited.contains(crtTrace)){
                continue;
            }
            visited.add(crtTrace);
            VFGNode crtNode = crtTrace.getNode();
            CheckStatus crtState = crtTrace.getState();


            for (VFGEdge outEdge : VFGForObj.getSuccsOf(crtNode)) {
                FlowKind flowKind = outEdge.kind();
                CheckStatus nextState = moveToNode(crtState, flowKind, true);
                if(nextState == CheckStatus.UnDef) continue;
                if(flowKind == FlowKind.FIELD_STORE && thisAlias.contains(outEdge.tgt())){
                    VFGFieldEdge fieldEdge = (VFGFieldEdge) outEdge;
                    fieldTypes.add(pta.typeOf(fieldEdge.field()));
                    if(isContextAwareField(inMethod, fieldEdge.field())){
                        return fieldTypes.size() <= fieldTypeThreshold;
                    }
                }else{
                    if(flowKind != FlowKind.FIELD_STORE || keyTypeCollector.isConcernedType(pta.typeOf(((VFGFieldEdge)outEdge).field()))){
                        if(outEdge.tgt() instanceof VFGVarNode) {
                             VFGVarNode vfgVarNode = (VFGVarNode) outEdge.tgt();
                        if (traversalMethods.contains(pta.methodOf(vfgVarNode.getVar()))) {
                            if(outEdge instanceof VFGFieldEdge && flowKind == FlowKind.FIELD_STORE){
                                fieldTypes.add(pta.typeOf(((VFGFieldEdge)outEdge).field()));
                            }
                            stack.push(new CheckTrace(vfgVarNode, nextState));
                        }
                        }else{
                            stack.push(new CheckTrace(outEdge.tgt(), nextState));
                        }
                    }
                }
            }
            for (VFGEdge inEdge : VFGForObj.getPredsOf(crtNode)) {
                FlowKind flowKind = inEdge.kind();
                CheckStatus nextState = moveToNode(crtState, flowKind, false);
                if(nextState == CheckStatus.UnDef) continue;
                if(flowKind == FlowKind.FIELD_LOAD && thisAlias.contains(inEdge.src())){
                    VFGFieldEdge fieldEdge = (VFGFieldEdge) inEdge;
                    fieldTypes.add(pta.typeOf(fieldEdge.field()));
                    if(isContextAwareField(inMethod, fieldEdge.field())) {
                        return fieldTypes.size() <= fieldTypeThreshold;
                    }
                }else{
                    if(flowKind != FlowKind.FIELD_LOAD || keyTypeCollector.isConcernedType(pta.typeOf(((VFGFieldEdge)inEdge).field()))){
                        if(inEdge.src() instanceof VFGVarNode) {
                            VFGVarNode vfgVarNode = (VFGVarNode) inEdge.src();
                        if (traversalMethods.contains(pta.methodOf(vfgVarNode.getVar()))) {
                            if(inEdge instanceof VFGFieldEdge && flowKind == FlowKind.FIELD_LOAD){
                                fieldTypes.add(pta.typeOf(((VFGFieldEdge)inEdge).field()));
                            }
                            stack.push(new CheckTrace(vfgVarNode, nextState));
                        }
                        }else{
                            stack.push(new CheckTrace(inEdge.src(), nextState));
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean isContextAwareField(Method method, Field field){
        Type t = ((DoopRichField) field).getType();
        if(!keyTypeCollector.isConcernedType(t)) return false;
        Set<Obj> recvObjs = methodToInvokeObjs.get(method);
        for (Obj recvObj : recvObjs) {
            if(TypeSystem.isClassOrInterfaceType(recvObj.getType())){
                if(fieldFlowRecorder.isConnceredField(recvObj, field)) return true;
            }
        }
        return false;
    }

    private CheckStatus moveToNode(CheckStatus crtState, FlowKind flowKind, boolean forward){

        if (crtState == CheckStatus.Allocation) {
            if(forward && flowKind == FlowKind.NEW){
                return CheckStatus.DirectVar;
            }
        }

        else if (crtState == CheckStatus.DirectVar){
            if(forward && flowKind == FlowKind.LOCAL_ASSIGN){
                return CheckStatus.DirectVar;
            }else if(forward && flowKind == FlowKind.FIELD_STORE){
                return CheckStatus.StoredInVar;
            }
        }

        else if (crtState == CheckStatus.StoredInVar){
            if(forward){
                // Forward
                if(flowKind == FlowKind.FIELD_STORE){
                    return CheckStatus.StoredInVar;
                }else if(flowKind == FlowKind.LOCAL_ASSIGN){
                    return CheckStatus.StoredInVar;
                }
            }
            else{
                // backForward
                if(flowKind == FlowKind.LOCAL_ASSIGN){
                    return CheckStatus.StoredInVar;
                }else if(flowKind == FlowKind.FIELD_LOAD){
                    return CheckStatus.StoredInVar;
                }
            }
        }

        return CheckStatus.UnDef;
    }


    private boolean canReturnOut(Obj obj){
        Stack<VFGNode> stack = new Stack<>();

        for (VFGEdge edge : VFGForObj.getSuccsOf(vfgNodeFactory.getObjNode(obj))) {
            if (edge.kind() != FlowKind.NEW) throw new RuntimeException("Unexpected edge kind: " + edge.kind());
            stack.push(edge.tgt());
        }

        Set<VFGNode> visited = new HashSet<>();
        while(!stack.isEmpty()){
            VFGNode crtNode = stack.pop();
            visited.add(crtNode);
            for (VFGEdge outEdge : VFGForObj.getSuccsOf(crtNode)) {
                if (outEdge.tgt() instanceof VFGVarNode) {
                    VFGVarNode vfgVarNode = (VFGVarNode) outEdge.tgt();
                    if( pta.isReturnVar(vfgVarNode.getVar())
                            && pta.methodOf(vfgVarNode.getVar()).equals(pta.methodOf(obj))){
                        return true;
                    }
                }

                if(outEdge.kind() == FlowKind.LOCAL_ASSIGN && !visited.contains(outEdge.tgt())){
                    stack.push(outEdge.tgt());
                }
            }

        }
        return false;

    }


    private Set<VFGNode> getAliasOf(VFGNode node, Set<Method> traversalMethods){
        Stack<VFGNode> stack = new Stack<>();
        stack.push(node);
        Set<VFGNode> visited = new HashSet<>();
        while(!stack.isEmpty()){
            VFGNode crtNode = stack.pop();
            visited.add(crtNode);
            if(crtNode instanceof VFGVarNode){
                VFGVarNode vfgVarNode = (VFGVarNode) crtNode;
                Method method = pta.methodOf(vfgVarNode.getVar());
                if(method != null){
                    traversalMethods.add(method);
                }

            }
            for (VFGEdge outEdge : VFGForObj.getSuccsOf(crtNode)) {
                if(outEdge.kind() == FlowKind.LOCAL_ASSIGN && !visited.contains(outEdge.tgt())){
                    stack.push(outEdge.tgt());
                }
            }
        }
        return visited;
    }
}
