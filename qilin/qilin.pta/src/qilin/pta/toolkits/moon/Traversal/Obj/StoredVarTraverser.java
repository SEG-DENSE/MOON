package qilin.pta.toolkits.moon.Traversal.Obj;


import pascal.taie.collection.MultiMap;
import pascal.taie.collection.Sets;
import qilin.core.builder.MethodCallDetail;
import qilin.core.pag.*;
import qilin.pta.toolkits.common.OAG;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import qilin.pta.toolkits.moon.Traversal.TravHelper;
import qilin.util.Assertions;
import qilin.pta.toolkits.moon.Graph.FieldPointsToGraph;
import qilin.pta.toolkits.moon.Graph.VFG;
import qilin.pta.toolkits.moon.Graph.FieldEdge;
import qilin.pta.toolkits.moon.Graph.FlowEdge;
import soot.ArrayType;
import soot.SootMethod;
import soot.Value;
import soot.jimple.spark.pag.SparkField;

import java.util.*;
import java.util.stream.Collectors;

public class StoredVarTraverser {

    private final VFG VFGForField;
    private final MethodCallDetail methodCallDetail;
    private final MultiMap<AllocNode, SootMethod> objToInvokedMethodsOn;
    private final OAG objectAllocationGraphWithArr;
    private final int maxCtxLayer;

    private final FieldPointsToGraph fieldPointsToGraph;
    private final Set<LocalVarNode> allocatedVars;

    private final TravHelper helper;
    private final PAG pag;
    MultiMap<SootMethod, AllocNode> mthToRecvObj;
    public StoredVarTraverser(MoonDataConstructor.MoonDataStructure moonData, int maxCtxLayer, TravHelper helper) {
        this.maxCtxLayer = maxCtxLayer;
        this.methodCallDetail = MethodCallDetail.v();
        this.VFGForField = moonData.vfgForField();
        this.objectAllocationGraphWithArr = moonData.oag();
        this.objToInvokedMethodsOn = moonData.objToIvkMtds();
        this.fieldPointsToGraph = moonData.fieldPointsToGraph();
        this.allocatedVars = moonData.allocVars();
        this.pag = moonData.pag();
        this.mthToRecvObj = moonData.mthToRecvObj();
        this.helper = helper;
    }
    public STraversalResult findSourceOfVarStoredIn(AllocNode obj, LocalVarNode varStored, int maxAllocLayerToTrace, SparkField __storedField) {
        SootMethod allocatedMethod = obj.getMethod();
        Deque<STraversalStatus> stack = new ArrayDeque<>(); // dfs
        Set<STraversalStatus> visited = Sets.newSet();
        STraversalResult traversalResult = new STraversalResult(maxAllocLayerToTrace, __storedField, varStored);
        traversalResult.addVisitedMethod(varStored.getMethod());
        int maxAllocatorLayer = getMaxAllocLayer(varStored, obj) - 1;
        if (maxAllocatorLayer == -1 - 1) return traversalResult; // -1 means var not in methods of the ctx obj tree.
        stack.push(new STraversalStatus(varStored, maxAllocatorLayer, 0));

        
        if(maxCtxLayer == 1 && obj.getType().toString().contains("javax.swing.event.EventListenerList")){
            // This is a special case for EventListenerList, since it cannot be precisely handled by the results of a context-insensitive pointer analysis.
            traversalResult.addMatchedCtxObjsOfParam(objectAllocationGraphWithArr.getPredsOf(obj), 1, varStored, Set.of(obj), true);
        }
        while (!stack.isEmpty()) {
            STraversalStatus crtTrace = stack.pop();
            if (visited.contains(crtTrace)) continue;
            visited.add(crtTrace);
            Node crtPtr = crtTrace.pointer;
            int crtCallStackLevel = crtTrace.callStackLevel;
            if (crtPtr == null || crtCallStackLevel > 10) continue;
            if (helper.reachingPTS(crtPtr).isEmpty()) continue;
            int crtAllocatorLevel = crtTrace.allocatorLevel;
            if(crtPtr instanceof LocalVarNode localVarNode && localVarNode.getMethod().equals(allocatedMethod)){
                traversalResult.hasMetParamOfAllocatedMethod();
            }
            if (crtPtr instanceof LocalVarNode && allocatedVars.contains(crtPtr)) {
                Set<AllocNode> pts = helper.reachingPTS(crtPtr);

                for (AllocNode newObj : pts) {
                    int allocatorLayer = -1;
                    if(newObj.equals(obj) || objectAllocationGraphWithArr.getSuccsOf(obj).contains(newObj)){
                        allocatorLayer = 0;
                    }else{
                        Map<AllocNode, Integer> ctxObjs = helper.getCtxObjsOf(obj);
                        for (AllocNode allocator : ctxObjs.keySet()) {
                            if(objectAllocationGraphWithArr.getSuccsOf(allocator).contains(newObj)){
                                allocatorLayer = ctxObjs.get(allocator);
                                break;
                            }
                        }
                    }
                    if(allocatorLayer != -1){
                        traversalResult.addNewlyAllocObj(newObj, allocatorLayer);
                    }
                }
                continue;
            }

            Set<Node> predOfParamPassing = Sets.newSet();
            for (FlowEdge inEdge : VFGForField.getPredsOf(crtPtr)) {
                FlowKind flowKind = inEdge.flowKind();
                Node predNode = inEdge.source();
                switch (flowKind) {
                    case INSTANCE_LOAD, CALL_STORE, FIELD_STORE -> {
                    }
                    case STATIC_LOAD, STATIC_STORE -> {
                        STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, flowKind);
                        if (!visited.contains(newPtrTrace)) {
                            stack.push(newPtrTrace);
                            if(predNode instanceof LocalVarNode localVarNode){
                                traversalResult.addVisitedMethod(localVarNode.getMethod());
                            }
                        }
                    }
                    case RETURN -> {
                        if(predNode instanceof LocalVarNode localVarNode && localVarNode.getMethod().isStatic()){
                            STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtPtr, crtTrace, FlowKind.STATIC_METHOD_RETURN);
                            if (!visited.contains(newPtrTrace)) {
                                stack.push(newPtrTrace);
                                traversalResult.addVisitedMethod(localVarNode.getMethod());
                            }
                        }
                    }
                    case THIS_PASSING -> {
                        List<Set<AllocNode>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                        for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                            Set<AllocNode> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                            if (ctxObjsOfLayer.isEmpty()) continue;
                            if (allocatorLayer == maxAllocLayerToTrace) {
                                // match finished.
                                if(connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj) != FieldRelation.NONE){
                                    traversalResult.addMatchedCtxObjsByThisAsParam(ctxObjsOfLayer, allocatorLayer);
                                }

                            } else {
                                if (allocatorLayer > 0 && allocatorLayer >= crtAllocatorLevel) {
                                    if(connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj)  != FieldRelation.NONE) {
                                        traversalResult.addMatchedCtxObjsByThisAsParam(ctxObjsOfLayer, allocatorLayer);
                                    }
                                }
                            }
                        }
                    }
                    
                    case CALL_LOAD -> {

                        if (helper.checkIfThis(predNode)) {
                            Set<Node> returnVars = getReturnVarOfThisMethodCall(predNode, crtPtr);
                            for (Node varReturnFrom : returnVars) {
                                STraversalStatus newPtrTrace = new STraversalStatus(varReturnFrom, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.THIS_METHOD_RETURN);
                                if (!visited.contains(newPtrTrace)) {
                                    stack.push(newPtrTrace);
                                }
                            }

                        } else {
                            if (hasSpecComplexFlow(crtTrace, FlowKind.CALL_LOAD)) continue;
                            STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.CALL_LOAD);
                            if (!visited.contains(newPtrTrace)) {
                                stack.push(newPtrTrace);
                            }
                        }

                    }
                    case FIELD_LOAD -> {
                        if (helper.checkIfThis(predNode)) {
                            if(maxCtxLayer == 1 && __storedField.getType().toString().contains("java.awt.image.SampleModel")){
                                if(crtTrace.getVisitedFlowCounter(FlowKind.THIS_FIELD_STORE_AND_LOAD) > 0){
                                    List<Set<AllocNode>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                                    for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                                        Set<AllocNode> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                                        if (ctxObjsOfLayer.isEmpty()) continue;
                                        if (allocatorLayer == maxAllocLayerToTrace || (allocatorLayer > 0 && allocatorLayer >= crtAllocatorLevel)) {
                                            // match finished.
                                            if(connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj) != FieldRelation.NONE){
                                                traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, varStored, Set.of(), false);
                                            }
                                        }
                                    }
                                }
                            }else{
                                SparkField __labeledField = ((FieldEdge)inEdge).field();
                                if(__labeledField instanceof Field labeledField && __storedField instanceof Field storedField){
                                    if(labeledField.getField().getDeclaringClass().equals(storedField.getField().getDeclaringClass())) // TODO: storeType?
                                        continue;
                                }
                            }
                            if (hasSpecComplexFlow(crtTrace, FlowKind.THIS_FIELD_STORE_AND_LOAD))
                                continue;
                            Set<Node> fieldStoredVar = getFieldStoredVar(predNode, crtPtr);
                            for (Node pointer : fieldStoredVar) {
                                STraversalStatus newPtrTrace = new STraversalStatus(pointer, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.THIS_FIELD_STORE_AND_LOAD);
                                newPtrTrace.needCheckFieldRelationWhenMeetNew = false;
                                if (!visited.contains(newPtrTrace)) {
                                    stack.push(newPtrTrace);
                                }
                            }

                        } else {
                            if (hasSpecComplexFlow(crtTrace, FlowKind.FIELD_LOAD)) continue;
                            STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.FIELD_LOAD);
                            if (!visited.contains(newPtrTrace)) {
                                stack.push(newPtrTrace);
                            }
                        }

                    }
                    case LOCAL_ASSIGN -> {
                        STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.LOCAL_ASSIGN);
                        if (!visited.contains(newPtrTrace)) {
                            stack.push(newPtrTrace);
                        }
                    }

                    case NEW ->  {
                    }
                    
                    case PARAMETER_PASSING ->  {
                        // leave for below.
                        predOfParamPassing.add(predNode);
                    }
                    default -> {
                        throw new RuntimeException("Unexpected flowKind: " + flowKind);
                    }
                }
            }
            
            if(!predOfParamPassing.isEmpty()) {
                SootMethod crtInMethod = getMethodOfPointer(crtPtr);
                if (crtInMethod.isStatic()) {
                    // in static method.
                    Set<AllocNode> layerOneCtxObjs = objectAllocationGraphWithArr.getPredsOf(obj);
                    if (crtInMethod.equals(obj.getMethod())) {
                        // in static allocated method of obj.
                        int objCtxSize = layerOneCtxObjs.size();
                        if (methodCallDetail.hasEmptyCtx(obj)) objCtxSize ++;
                        if (objCtxSize > 1 && 1 >= crtAllocatorLevel) {
                            traversalResult.addMatchedCtxObjsOfParam(layerOneCtxObjs, 1, (LocalVarNode) crtPtr, predOfParamPassing, true);
                        }
                    }else if(maxAllocLayerToTrace == 2 && crtAllocatorLevel >= 1){
                        // in another static method.
                        FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                        if(checkFieldRelation(fieldRelation, predOfParamPassing, varStored)){
                            if(ctxUnderLimited(obj, layerOneCtxObjs)){
                                List<Set<AllocNode>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                                if(ctxObjs.size() >= 3){
                                    Set<AllocNode> layerTwoCtxObjs = ctxObjs.get(2);
                                    if(mthToRecvObj.get(crtInMethod).size() > 1) {
                                        traversalResult.addMatchedCtxObjsOfParam(layerTwoCtxObjs, 2, (LocalVarNode) crtPtr, predOfParamPassing, true);
                                    }
                                }

                            }
                        }
                    }

                    SootMethod callerOfStatic = crtTrace.getStaticCallStackTop();
                    for (Node pred : predOfParamPassing) { // static
                        if (callerOfStatic != null && !callerOfStatic.equals(getMethodOfPointer(pred)))
                            continue; // skip suspicious caller of static method.
                        if (getMethodOfPointer(crtPtr).equals(getMethodOfPointer(pred)))
                            continue; // skip static recursive call.
                        STraversalStatus newPtrTrace = new STraversalStatus(pred, crtAllocatorLevel, crtCallStackLevel, null, crtTrace, FlowKind.STATIC_PARAMETER_PASSING);
                        traversalResult.addVisitedMethod(getMethodOfPointer(pred));
                        if (!visited.contains(newPtrTrace)) {
                            stack.push(newPtrTrace);
                        }
                    }

                    // end of static methods.
                }
                else {
                    // non-static
                    if (predOfParamPassing.stream().allMatch(pred -> checkIfThisCallOnArg(pred, crtPtr))) {
                        // all called by this variable.
                        for (Node pred : predOfParamPassing) {
                            if (falseParamPassingFlow(crtPtr, pred, obj)) continue;
                            List<Set<AllocNode>> ctxObjs = helper.collectCtxObjCalledOn(pred, obj);
                            if(ctxObjs.stream().anyMatch(s -> !s.isEmpty())){
                                STraversalStatus newPtrTrace = new STraversalStatus(pred, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.THIS_PARAM_PASSING);
                                if (!visited.contains(newPtrTrace)) {
                                    stack.push(newPtrTrace);
                                    traversalResult.addVisitedMethod(getMethodOfPointer(pred));
                                }
                            }
                        }
                    }
                    else {

                        List<Set<AllocNode>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                        for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                            Set<AllocNode> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                            if (ctxObjsOfLayer.isEmpty()) continue;
                            if (allocatorLayer >= maxAllocLayerToTrace) {
                                Assertions.check(allocatorLayer == maxAllocLayerToTrace, "allocatorLayer should be equal to maxAllocLayerToTrace");
                                // match finished.
                                FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                                if(checkFieldRelation(fieldRelation, predOfParamPassing, varStored)){
                                    traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, (LocalVarNode) crtPtr, predOfParamPassing, false);
                                    break;
                                }
                            }
                            else {
                                boolean toBreak = false;
                                if (allocatorLayer >= crtAllocatorLevel) {
                                    FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                                    if(checkFieldRelation(fieldRelation, predOfParamPassing, varStored)){
                                        traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, (LocalVarNode) crtPtr, predOfParamPassing, false);
                                        toBreak = true;
                                    }
                                }
                                // continue match more layer.
                                for (Node pred : predOfParamPassing) {
                                    if (falseParamPassingFlow(crtPtr, pred, ctxObjsOfLayer)) continue;
                                    STraversalStatus newPtrTrace = new STraversalStatus(pred, allocatorLayer, crtCallStackLevel + 1, crtTrace, FlowKind.PARAMETER_PASSING);
                                    if (!visited.contains(newPtrTrace)) {
                                        stack.push(newPtrTrace);
                                        traversalResult.addVisitedMethod(getMethodOfPointer(pred));
                                    }
                                }
                                if (toBreak) break;
                            }
                        }

                    }
                }
            }
        }

        return traversalResult;
    }

    private boolean ctxUnderLimited(AllocNode obj, Set<AllocNode> layerOneCtxObjs) {
        return layerOneCtxObjs.stream().mapToInt(o -> objectAllocationGraphWithArr.getPredsOf(o).size()).sum() < 300;
    }

    private boolean checkIfThisCallOnArg(Node arg, Node param) {
        Set<Value> recvVar = methodCallDetail.getRecvValueOfArgAndParam((LocalVarNode) arg, (LocalVarNode) param);
        return recvVar.stream().allMatch(v -> {
            LocalVarNode recvVarNode = pag.findLocalVarNode(v);
            return helper.checkIfThis(recvVarNode);
        });
    }





    private int getMaxAllocLayer(Node crtPtr, AllocNode obj) {
        Map<AllocNode, Integer> ctxs = helper.getCtxObjsOf(obj);
        Set<AllocNode> ctxObjs = ctxs.keySet();
        MultiMap<Object, SootMethod> usageCtxAndCallerPairs = methodCallDetail.usageCtxAndCallerOf(getMethodOfPointer(crtPtr));

        Set<AllocNode> matchCtxObjs = usageCtxAndCallerPairs.keySet().stream().filter(ctxObjs::contains).map(o -> (AllocNode)o).collect(Collectors.toSet());
        return matchCtxObjs.stream().mapToInt(ctxs::get).min().orElse(-1);
    }







    private boolean hasSpecComplexFlow(STraversalStatus crtTrace, FlowKind flowKind) {
        switch (flowKind) {
            case THIS_FIELD_STORE_AND_LOAD -> {
                int callLoadFreq = crtTrace.getVisitedFlowCounter(FlowKind.CALL_LOAD);
                int paramPassingFreq = crtTrace.getVisitedFlowCounter(FlowKind.PARAMETER_PASSING);
                int unwrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_LOAD);
                int wrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_STORE);
                return callLoadFreq + paramPassingFreq + unwrappedFlowFreq + wrappedFlowFreq > 2;
            }
            case CALL_LOAD -> {
                int callLoadFreq = crtTrace.getVisitedFlowCounter(FlowKind.CALL_LOAD);
                int wrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_STORE);
                int unwrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_LOAD);
                return callLoadFreq + wrappedFlowFreq + unwrappedFlowFreq > 2;
            }
            case FIELD_LOAD -> {

            }
        }
        return false;
    }

    private Set<Node> getReturnVarOfThisMethodCall(Node predAkaThis, Node crtPtr) {
        Set<AllocNode> thisPts = helper.reachingPTS(predAkaThis);
        Set<Node> preds = Sets.newSet();
        for (FlowEdge inEdge : VFGForField.getPredsOf(crtPtr)) {
            if(inEdge.flowKind().equals(FlowKind.RETURN)){
                SootMethod inMethod = getMethodOfPointer(inEdge.source());
                for (AllocNode thisObj : thisPts) {
                    if (objToInvokedMethodsOn.get(thisObj).contains(inMethod)) {
                        preds.add(inEdge.source());
                        break;
                    }
                }
            }
        }
        return preds;
    }

    private Set<Node> getFieldStoredVar(Node pred, Node crtPtr) {
        Set<Node> ptrStoredIn = Sets.newSet();
        Set<AllocNode> thisPts = helper.reachingPTS(pred);
        AllocNode thisObj;


        for (FlowEdge edge : VFGForField.getPredsOf(crtPtr)) {
            if(edge.flowKind().equals(FlowKind.INSTANCE_LOAD)){
                ContextField instanceField = (ContextField) edge.source();

                if (thisPts.contains(instanceField.getBase()) && !VFGForField.getPredsOf(instanceField).isEmpty()) {
                    thisObj = instanceField.getBase();

                    for (FlowEdge inEdge : VFGForField.getPredsOf(instanceField)) {
                        SootMethod inMethod = getMethodOfPointer(inEdge.source());
                        if (objToInvokedMethodsOn.get(thisObj).contains(inMethod)) {
                            ptrStoredIn.add(inEdge.source());
                        }
                    }
                }
            }
        }
        return ptrStoredIn;
    }




    private boolean falseParamPassingFlow(Node current, Node pred, Set<AllocNode> objs) {
        Set<Value> recvVars = methodCallDetail.getRecvValueOfArgAndParam((LocalVarNode) pred, (LocalVarNode) current);
        return recvVars.stream().noneMatch(v -> {
            LocalVarNode recvVarNode = pag.findLocalVarNode(v);
            return Sets.haveOverlap(objs, helper.reachingPTS(recvVarNode));
        });
    }
    private boolean falseParamPassingFlow(Node current, Node pred, AllocNode obj) {

        if (objToInvokedMethodsOn.containsKey(obj) && objToInvokedMethodsOn.get(obj).contains(getMethodOfPointer(current))) {
            Set<Value> recvVars = methodCallDetail.getRecvValueOfArgAndParam((LocalVarNode) pred, (LocalVarNode) current);
            return recvVars.stream().noneMatch(v -> {
                LocalVarNode recvVarNode = pag.findLocalVarNode(v);
                return helper.reachingPTS(recvVarNode).contains(obj);
            });
        }else{
            SootMethod inMethod = getMethodOfPointer(current);
            if(inMethod.isStatic()){
                return false;
            }
            VarNode calleeThis = pag.getMethodPAG(inMethod).nodeFactory().caseThis();
            Set<Value> recvVars = methodCallDetail.getRecvValueOfArgAndParam((LocalVarNode) pred, (LocalVarNode) current);
            return recvVars.stream().noneMatch(v -> {
                LocalVarNode recvVar = pag.findLocalVarNode(v);
                return Sets.haveOverlap(helper.reachingPTS(calleeThis), helper.reachingPTS(recvVar));
            });
        }
    }

    private boolean checkFieldRelation(FieldRelation fieldRelation, Set<Node> preds, LocalVarNode varStored){
        if(fieldRelation == FieldRelation.NONE) return false;
        if(fieldRelation == FieldRelation.SAME) return true;
        if(fieldRelation == FieldRelation.POINT_TO){

            Set<AllocNode> varStoredPTS = helper.reachingPTS(varStored);
            List<Set<AllocNode>> predsFieldPTS = new ArrayList<>();
            for (Node pred : preds) {
                Set<AllocNode> predPts = helper.reachingPTS(pred);
                Set<AllocNode> predFieldPTS = Sets.newSet(predPts.stream().map(fieldPointsToGraph::getFieldPointsTo).filter(s -> !s.isEmpty()).flatMap(Set::stream).collect(Collectors.toSet()));
                predFieldPTS.retainAll(varStoredPTS);
                predsFieldPTS.add(predFieldPTS);
            }
            for (int i = 0; i < predsFieldPTS.size(); i++) {
                for (int j = i + 1; j < predsFieldPTS.size(); j++) {
                    if (Collections.disjoint(predsFieldPTS.get(i), predsFieldPTS.get(j))) {
                        return true; // Found two sets with different elements
                    }
                }
            }
            return false;
        }
        if(fieldRelation == FieldRelation.POINT_FROM){
            // param wrapp
            if(preds.size() <= 1) return false;
            return true;
        }
        return false;
    }
    private FieldRelation connectedUnderLimitNumOfField(Node varStoredIn, Set<AllocNode> allocatorDepPTS, AllocNode obj){
        if(obj.getType() instanceof ArrayType) return FieldRelation.SAME;
        Set<AllocNode> inFlowPTS = helper.reachingPTS(varStoredIn);
        if(Sets.haveOverlap(inFlowPTS, allocatorDepPTS)) return FieldRelation.SAME;
        Set<AllocNode> allocFieldPTS = allocatorDepPTS.parallelStream().map(fieldPointsToGraph::getFieldPointsTo).flatMap(Set::stream).collect(Collectors.toSet());
        if(Sets.haveOverlap(inFlowPTS, allocFieldPTS)) return FieldRelation.POINT_TO;
        Set<AllocNode> allcFieldFrom = allocatorDepPTS.parallelStream().map(fieldPointsToGraph::getFieldPointsFrom).flatMap(Set::stream).collect(Collectors.toSet());
        if(Sets.haveOverlap(inFlowPTS, allcFieldFrom)) return FieldRelation.POINT_FROM;
        return FieldRelation.NONE;
    }



    
    private SootMethod getMethodOfPointer(Node n){
        if(n instanceof LocalVarNode localVarNode){
            return localVarNode.getMethod();
        }
        throw new RuntimeException("Unexpected node type: " + n.getClass().getName());
    }

    private enum FieldRelation {
        NONE,
        POINT_TO,
        POINT_FROM,
        SAME
    }
}
