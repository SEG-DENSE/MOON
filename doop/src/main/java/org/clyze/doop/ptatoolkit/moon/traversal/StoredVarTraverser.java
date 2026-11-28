package org.clyze.doop.ptatoolkit.moon.traversal;


import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceMethod;
import org.clyze.doop.ptatoolkit.moon.Util;
import org.clyze.doop.ptatoolkit.moon.doop.DoopCallGraph;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.moon.support.FieldPointsToGraph;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.*;
import java.util.stream.Collectors;

public class StoredVarTraverser {

    private final VFG VFGForField;

    private final MultiMap<Obj, Method> objToInvokedMethodsOn;
    private final DirectedGraph<Obj> oag;
    private final int maxCtxLayer;

    private final FieldPointsToGraph fieldPointsToGraph;
    private final Set<VFGVarNode> allocatedVars;

    private final TravHelper helper;
    private final MultiMap<Method, Obj> mthToRecvObj;
    private final DoopPointsToAnalysisForMoon pta;
    private final DoopCallGraph callGraph;

    public StoredVarTraverser(MoonDataConstructor.MoonDataStructure moonData, int maxCtxLayer, TravHelper helper) {
        this.maxCtxLayer = maxCtxLayer;
        this.VFGForField = moonData.vfgForField();
        this.oag = moonData.oag();
        this.objToInvokedMethodsOn = moonData.objToIvkMtds();
        this.fieldPointsToGraph = moonData.fieldPointsToGraph();
        this.allocatedVars = moonData.allocatedVars();
        this.mthToRecvObj = moonData.mthToRecvObj();
        this.helper = helper;
        this.pta = moonData.pta();
        callGraph = pta.getCallGraph();
    }

    public STraversalResult findSourceOfVarStoredIn(Obj obj, VFGVarNode varStored, int maxAllocLayerToTrace, Field __storedField) {
        Method allocatedMethod = pta.methodOf(obj);
        Deque<STraversalStatus> stack = new ArrayDeque<>(); // dfs
        Set<STraversalStatus> visited = new HashSet<>();
        STraversalResult traversalResult = new STraversalResult(maxAllocLayerToTrace, __storedField, varStored);
        traversalResult.addVisitedMethod(pta.methodOf(varStored.getVar()));
        int maxAllocatorLayer = getMaxAllocLayer(varStored, obj) - 1;
        if (maxAllocatorLayer == -1 - 1) return traversalResult; // -1 means var not in methods of the ctx obj tree.
        stack.push(new STraversalStatus(varStored, maxAllocatorLayer, 0));


        if (maxCtxLayer == 1 ) {
            String objStr = obj.getType().toString();
            if (objStr.contains("javax.swing.event.EventListenerList") ||
                objStr.contains("org.sunflow.util.FastHashMap"))
            // This is a special case for EventListenerList, since it cannot be precisely handled by the results of a context-insensitive pointer analysis.
            traversalResult.addMatchedCtxObjsOfParam(oag.predsOf(obj), 1, varStored, Collections.singleton(varStored), true);
        }
        while (!stack.isEmpty()) {
            STraversalStatus crtTrace = stack.pop();
            if (visited.contains(crtTrace)) continue;
            visited.add(crtTrace);
            VFGNode crtPtr = crtTrace.pointer;
            int crtCallStackLevel = crtTrace.callStackLevel;
            if (crtPtr == null || crtCallStackLevel > 10) continue;
            if (helper.reachingPTS(crtPtr).isEmpty()) continue;
            int crtAllocatorLevel = crtTrace.allocatorLevel;
            if (crtPtr instanceof VFGVarNode) {
                VFGVarNode vfgVarNode = (VFGVarNode) crtPtr;
                if (pta.methodOf(vfgVarNode.getVar()).equals(allocatedMethod))
                    traversalResult.hasMetParamOfAllocatedMethod();
            }
            if (crtPtr instanceof VFGVarNode && allocatedVars.contains(crtPtr)) {
                Set<Obj> pts = helper.reachingPTS(crtPtr);

                for (Obj newObj : pts) {
                    int allocatorLayer = -1;
                    if (newObj.equals(obj) || oag.succsOf(obj).contains(newObj)) {
                        allocatorLayer = 0;
                    } else {
                        Map<Obj, Integer> ctxObjs = helper.getCtxObjsOf(obj);
                        for (Obj allocator : ctxObjs.keySet()) {
                            if (oag.succsOf(allocator).contains(newObj)) {
                                allocatorLayer = ctxObjs.get(allocator);
                                break;
                            }
                        }
                    }
                    if (allocatorLayer != -1) {
                        traversalResult.addNewlyAllocObj(newObj, allocatorLayer);
                    }
                }
                continue;
            }

            Set<VFGNode> predOfParamPassing = new HashSet<>();
            for (VFGEdge inEdge : VFGForField.getPredsOf(crtPtr)) {
                FlowKind flowKind = inEdge.kind();
                VFGNode predNode = inEdge.src();
                if (flowKind == FlowKind.INSTANCE_LOAD || flowKind == FlowKind.CALL_STORE || flowKind == FlowKind.FIELD_STORE) {

                } else if (flowKind == FlowKind.STATIC_LOAD || flowKind == FlowKind.STATIC_STORE) {

                    STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, flowKind);
                    if (!visited.contains(newPtrTrace)) {
                        stack.push(newPtrTrace);
                        if (predNode instanceof VFGVarNode) {
                            VFGVarNode vfgVarNode = (VFGVarNode) predNode;
                            traversalResult.addVisitedMethod(pta.methodOf(vfgVarNode.getVar()));
                        }
                    }
                }
                else if (flowKind == FlowKind.RETURN) {
                    if (predNode instanceof VFGVarNode && pta.methodOf(((VFGVarNode) predNode).getVar()).isStatic()) {
                        STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel,
                                crtCallStackLevel, crtPtr, crtTrace, FlowKind.STATIC_METHOD_RETURN, getMethodOfPointer(crtPtr));
                        if (!visited.contains(newPtrTrace)) {
                            stack.push(newPtrTrace);
                            traversalResult.addVisitedMethod(pta.methodOf(((VFGVarNode) predNode).getVar()));
                        }
                    }
                }
                else if (flowKind == FlowKind.THIS_PASSING) {
                    List<Set<Obj>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                    for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                        Set<Obj> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                        if (ctxObjsOfLayer.isEmpty()) continue;
                        if (allocatorLayer == maxAllocLayerToTrace) {
                            // match finished.
                            if (connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj) != FieldRelation.NONE) {
                                traversalResult.addMatchedCtxObjsByThisAsParam(ctxObjsOfLayer, allocatorLayer);
                            }

                        } else {
                            if (allocatorLayer > 0 && allocatorLayer >= crtAllocatorLevel) {
                                if (connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj) != FieldRelation.NONE) {
                                    traversalResult.addMatchedCtxObjsByThisAsParam(ctxObjsOfLayer, allocatorLayer);
                                }
                            }
                        }
                    }
                }
                else if (flowKind == FlowKind.CALL_LOAD) {

                    if (helper.checkIfThis(predNode)) {
                        Set<VFGNode> returnVars = getReturnVarOfThisMethodCall(predNode, crtPtr);
                        for (VFGNode varReturnFrom : returnVars) {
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
                else if (flowKind == FlowKind.FIELD_LOAD) {
                    if (helper.checkIfThis(predNode)) {
                        if (maxCtxLayer == 1 && pta.typeOf(__storedField).toString().contains("java.awt.image.SampleModel")) {
                            if (crtTrace.getVisitedFlowCounter(FlowKind.THIS_FIELD_STORE_AND_LOAD) > 0) {
                                List<Set<Obj>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                                for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                                    Set<Obj> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                                    if (ctxObjsOfLayer.isEmpty()) continue;
                                    if (allocatorLayer == maxAllocLayerToTrace || (allocatorLayer > 0 && allocatorLayer >= crtAllocatorLevel)) {
                                        // match finished.
                                        if (connectedUnderLimitNumOfField(varStored, ctxObjsOfLayer, obj) != FieldRelation.NONE) {
                                            traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, varStored, Collections.emptySet(), false);
                                        }
                                    }
                                }
                            }
                        } else {
                            Field __labeledField = ((VFGFieldEdge) inEdge).field();
                            if (pta.notArrayIndex(__labeledField) && pta.notArrayIndex(__storedField)) {
                                if (pta.declaringTypeOf(__labeledField).equals(pta.declaringTypeOf(__storedField)))
                                    continue;
                            }
                        }
                        if (hasSpecComplexFlow(crtTrace, FlowKind.THIS_FIELD_STORE_AND_LOAD))
                            continue;
                        Set<VFGNode> fieldStoredVar = getFieldStoredVar(predNode, crtPtr);
                        for (VFGNode pointer : fieldStoredVar) {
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
                else if (flowKind == FlowKind.LOCAL_ASSIGN) {
                    STraversalStatus newPtrTrace = new STraversalStatus(predNode, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.LOCAL_ASSIGN);
                    if (!visited.contains(newPtrTrace)) {
                        stack.push(newPtrTrace);
                    }
                }
                else if (flowKind == FlowKind.NEW) {
                } else if (flowKind == FlowKind.PARAMETER_PASSING) {
                    // leave for below.
                    predOfParamPassing.add(predNode);
                } else {
                    throw new RuntimeException("Unexpected flowKind: " + flowKind);
                }

            }

            if (!predOfParamPassing.isEmpty()) {
                Method crtInMethod = getMethodOfPointer(crtPtr);
                if (crtInMethod.isStatic()) {
                    // in static method.
                    Collection<Obj> layerOneCtxObjs = oag.predsOf(obj);
                    if (crtInMethod.equals(pta.methodOf(obj))) {
                        // in static allocated method of obj.
                        int ctxSize = callGraph.calledByCinit(crtInMethod) ? layerOneCtxObjs.size() + 1 : layerOneCtxObjs.size();
                        if (ctxSize > 1 && 1 >= crtAllocatorLevel) {
                            FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                            if (checkFieldRelation(fieldRelation, predOfParamPassing, varStored)) {
                                traversalResult.addMatchedCtxObjsOfParam(layerOneCtxObjs, 1, (VFGVarNode) crtPtr, predOfParamPassing, true);
                            }
                        }
                    } else if (maxAllocLayerToTrace == 2 && crtAllocatorLevel >= 1) {
                        // in another static method.
                        FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                        if (checkFieldRelation(fieldRelation, predOfParamPassing, varStored)) {
                            if (ctxUnderLimited(obj, layerOneCtxObjs)) {
                                List<Set<Obj>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                                if (ctxObjs.size() >= 3) {
                                    Set<Obj> layerTwoCtxObjs = ctxObjs.get(2);
                                    if (mthToRecvObj.get(crtInMethod).size() > 1) {
                                        traversalResult.addMatchedCtxObjsOfParam(layerTwoCtxObjs, 2, (VFGVarNode) crtPtr, predOfParamPassing, true);
                                    }
                                }

                            }
                        }
                    }

                    Method callerOfStatic = crtTrace.getStaticCallStackTop();
                    for (VFGNode pred : predOfParamPassing) { // static
                        if (callerOfStatic != null && !callerOfStatic.equals(getMethodOfPointer(pred)))
                            continue; // skip suspicious caller of static method.
                        if (getMethodOfPointer(crtPtr).equals(getMethodOfPointer(pred)))
                            continue; // skip static recursive call.
                        STraversalStatus newPtrTrace = new STraversalStatus(pred, crtAllocatorLevel,
                                crtCallStackLevel, null, crtTrace, FlowKind.STATIC_PARAMETER_PASSING, null);
                        traversalResult.addVisitedMethod(getMethodOfPointer(pred));
                        if (!visited.contains(newPtrTrace)) {
                            stack.push(newPtrTrace);
                        }
                    }

                    // end of static methods.
                } else {
                    // non-static
                    if (predOfParamPassing.stream().allMatch(pred -> checkIfThisCallOnArg(pred, crtPtr))) {
                        // all called by this variable.
                        for (VFGNode pred : predOfParamPassing) {
                            if (falseParamPassingFlow(crtPtr, pred, obj)) continue;
                            List<Set<Obj>> ctxObjs = helper.collectCtxObjCalledOn(pred, obj);
                            if (ctxObjs.stream().anyMatch(s -> !s.isEmpty())) {
                                STraversalStatus newPtrTrace = new STraversalStatus(pred, crtAllocatorLevel, crtCallStackLevel, crtTrace, FlowKind.THIS_PARAM_PASSING);
                                if (!visited.contains(newPtrTrace)) {
                                    stack.push(newPtrTrace);
                                    traversalResult.addVisitedMethod(getMethodOfPointer(pred));
                                }
                            }
                        }
                    } else {

                        List<Set<Obj>> ctxObjs = helper.collectCtxObjCalledOn(crtPtr, obj);
                        for (int allocatorLayer = 0; allocatorLayer < ctxObjs.size(); allocatorLayer++) {
                            Set<Obj> ctxObjsOfLayer = ctxObjs.get(allocatorLayer);
                            if (ctxObjsOfLayer.isEmpty()) continue;
                            if (allocatorLayer >= maxAllocLayerToTrace) {
                                if (allocatorLayer != maxAllocLayerToTrace) {
                                    throw new RuntimeException("allocatorLayer should be equal to maxAllocLayerToTrace");
                                }
                                // match finished.
                                FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                                if (checkFieldRelation(fieldRelation, predOfParamPassing, varStored)) {
                                    traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, (VFGVarNode) crtPtr, predOfParamPassing, false);
                                    break;
                                }
                            } else {
                                boolean toBreak = false;
                                if (allocatorLayer >= crtAllocatorLevel) {
                                    FieldRelation fieldRelation = connectedUnderLimitNumOfField(varStored, helper.reachingPTS(crtPtr), obj);
                                    if (checkFieldRelation(fieldRelation, predOfParamPassing, varStored)) {
                                        traversalResult.addMatchedCtxObjsOfParam(ctxObjsOfLayer, allocatorLayer, (VFGVarNode) crtPtr, predOfParamPassing, false);
                                        toBreak = true;
                                    }
                                }
                                // continue match more layer.
                                for (VFGNode pred : predOfParamPassing) {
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

    private boolean ctxUnderLimited(Obj obj, Collection<Obj> layerOneCtxObjs) {
        return layerOneCtxObjs.stream().mapToInt(o -> oag.predsOf(o).size()).sum() < 300;
    }

    private boolean checkIfThisCallOnArg(VFGNode arg, VFGNode param) {
        Set<VFGVarNode> recvVar = callGraph.getRecvValueOfArgToParam((VFGVarNode) arg, (VFGVarNode) param);
        return recvVar.stream().allMatch(helper::checkIfThis);
    }


    private int getMaxAllocLayer(VFGNode crtPtr, Obj obj) {
        Map<Obj, Integer> ctxs = helper.getCtxObjsOf(obj);
        Set<Obj> ctxObjs = ctxs.keySet();
        MultiMap<Object, Method> usageCtxAndCallerPairs = callGraph.usageCtxAndCallerOf(getMethodOfPointer(crtPtr));

        Set<Obj> matchCtxObjs = usageCtxAndCallerPairs.keySet().stream().filter(ctxObjs::contains).map(o -> (Obj) o).collect(Collectors.toSet());
        return matchCtxObjs.stream().mapToInt(ctxs::get).min().orElse(-1);
    }


    private boolean hasSpecComplexFlow(STraversalStatus crtTrace, FlowKind flowKind) {

        if (flowKind == FlowKind.THIS_FIELD_STORE_AND_LOAD) {
            int callLoadFreq = crtTrace.getVisitedFlowCounter(FlowKind.CALL_LOAD);
            int paramPassingFreq = crtTrace.getVisitedFlowCounter(FlowKind.PARAMETER_PASSING);
            int unwrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_LOAD);
            int wrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_STORE);
            return callLoadFreq + paramPassingFreq + unwrappedFlowFreq + wrappedFlowFreq > 2;
        }
        if (flowKind == FlowKind.CALL_LOAD) {
            int callLoadFreq = crtTrace.getVisitedFlowCounter(FlowKind.CALL_LOAD);
            int wrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_STORE);
            int unwrappedFlowFreq = crtTrace.getVisitedFlowCounter(FlowKind.FIELD_LOAD);
            return callLoadFreq + wrappedFlowFreq + unwrappedFlowFreq > 2;
        }
        if (flowKind == FlowKind.FIELD_LOAD) {

        }

        return false;
    }

    private Set<VFGNode> getReturnVarOfThisMethodCall(VFGNode predAkaThis, VFGNode crtPtr) {
        Set<Obj> thisPts = helper.reachingPTS(predAkaThis);
        Set<VFGNode> preds = new HashSet<>();
        for (VFGEdge inEdge : VFGForField.getPredsOf(crtPtr)) {
            if (inEdge.kind().equals(FlowKind.RETURN)) {
                Method inMethod = getMethodOfPointer(inEdge.src());
                for (Obj thisObj : thisPts) {
                    if (objToInvokedMethodsOn.get(thisObj).contains(inMethod)) {
                        preds.add(inEdge.src());
                        break;
                    }
                }
            }
        }
        return preds;
    }

    private Set<VFGNode> getFieldStoredVar(VFGNode pred, VFGNode crtPtr) {
        Set<VFGNode> ptrStoredIn = new HashSet<>();
        Set<Obj> thisPts = helper.reachingPTS(pred);
        Obj thisObj;


        for (VFGEdge edge : VFGForField.getPredsOf(crtPtr)) {
            if (edge.kind().equals(FlowKind.INSTANCE_LOAD)) {
                VFGInstanceFieldNode instanceField = (VFGInstanceFieldNode) edge.src();

                if (thisPts.contains(instanceField.getBase()) && !VFGForField.getPredsOf(instanceField).isEmpty()) {
                    thisObj = instanceField.getBase();

                    for (VFGEdge inEdge : VFGForField.getPredsOf(instanceField)) {
                        Method inMethod = getMethodOfPointer(inEdge.src());
                        if (objToInvokedMethodsOn.get(thisObj).contains(inMethod)) {
                            ptrStoredIn.add(inEdge.src());
                        }
                    }
                }
            }
        }
        return ptrStoredIn;
    }


    private boolean falseParamPassingFlow(VFGNode current, VFGNode pred, Set<Obj> objs) {
        Set<VFGVarNode> recvVars = callGraph.getRecvValueOfArgToParam((VFGVarNode) pred, (VFGVarNode) current);
        return recvVars.stream().allMatch(v -> Collections.disjoint(objs, helper.reachingPTS(v)));
    }

    private boolean falseParamPassingFlow(VFGNode current, VFGNode pred, Obj obj) {

        if (objToInvokedMethodsOn.containsKey(obj) && objToInvokedMethodsOn.get(obj).contains(getMethodOfPointer(current))) {
            Set<VFGVarNode> recvVars = callGraph.getRecvValueOfArgToParam((VFGVarNode) pred, (VFGVarNode) current);
            return recvVars.stream().noneMatch(v -> helper.reachingPTS(v).contains(obj));
        } else {
            Method inMethod = getMethodOfPointer(current);
            if (inMethod.isStatic()) {
                return false;
            }
            DoopInstanceMethod instanceMethod = (DoopInstanceMethod) inMethod;
            Variable calleeThis = instanceMethod.getThis();
            Set<VFGVarNode> recvVars = callGraph.getRecvValueOfArgToParam((VFGVarNode) pred, (VFGVarNode) current);
            return recvVars.stream().allMatch(v ->
                    Collections.disjoint(pta.pointsToSetOf(calleeThis), helper.reachingPTS(v)));
        }
    }

    private boolean checkFieldRelation(FieldRelation fieldRelation, Set<VFGNode> preds, VFGVarNode varStored) {
        if (fieldRelation == FieldRelation.NONE) return false;
        if (fieldRelation == FieldRelation.SAME) return true;
        if (fieldRelation == FieldRelation.POINT_TO) {

            Set<Obj> varStoredPTS = helper.reachingPTS(varStored);
            List<Set<Obj>> predsFieldPTS = new ArrayList<>();
            for (VFGNode pred : preds) {
                Set<Obj> predPts = helper.reachingPTS(pred);
                Set<Obj> predFieldPTS = new HashSet<>(predPts.stream().map(fieldPointsToGraph::getFieldPointsTo).flatMap(Set::stream).collect(Collectors.toSet()));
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
        if (fieldRelation == FieldRelation.POINT_FROM) {
            // param wrapp
            if (preds.size() <= 1) return false;
            return true;
        }
        return false;
    }

    private FieldRelation connectedUnderLimitNumOfField(VFGNode varStoredIn, Set<Obj> allocatorDepPTS, Obj obj) {
        if (obj.getType() instanceof DoopArrayType) return FieldRelation.SAME;
        Set<Obj> inFlowPTS = helper.reachingPTS(varStoredIn);
        if (Util.haveOverlap(inFlowPTS, allocatorDepPTS)) return FieldRelation.SAME;
        if (!fieldPointsToGraph.isValid()) return FieldRelation.SAME;
        Set<Obj> allocFieldPTS = allocatorDepPTS.parallelStream().map(fieldPointsToGraph::getFieldPointsTo).flatMap(Set::stream).collect(Collectors.toSet());
        if (Util.haveOverlap(inFlowPTS, allocFieldPTS)) return FieldRelation.POINT_TO;
        Set<Obj> allcFieldFrom = allocatorDepPTS.parallelStream().map(fieldPointsToGraph::getFieldPointsFrom).flatMap(Set::stream).collect(Collectors.toSet());
        if (Util.haveOverlap(inFlowPTS, allcFieldFrom)) return FieldRelation.POINT_FROM;
        return FieldRelation.NONE;
    }


    private Method getMethodOfPointer(VFGNode n) {
        if (n instanceof VFGVarNode) {
            VFGVarNode vfgVarNode = (VFGVarNode) n;
            return pta.methodOf(vfgVarNode.getVar());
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
