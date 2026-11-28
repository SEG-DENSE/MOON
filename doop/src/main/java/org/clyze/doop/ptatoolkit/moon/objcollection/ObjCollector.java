package org.clyze.doop.ptatoolkit.moon.objcollection;

import org.clyze.doop.ptatoolkit.moon.Moon;
import org.clyze.doop.ptatoolkit.moon.Util;
import org.clyze.doop.ptatoolkit.moon.doop.DoopCallGraph;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.factgen.FactGeneration;
import org.clyze.doop.ptatoolkit.moon.graph.LabeledGraph;
import org.clyze.doop.ptatoolkit.moon.support.FieldPointsToGraph;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.traversal.STraversalResult;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.*;

public class ObjCollector {
    public static final Logger logger = LoggerFactory.getLogger(ObjCollector.class);
    private final int maxCtxLayer;
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final PartialChecker partialChecker;
    private final DoopCallGraph callGraph;
    private final DoopPointsToAnalysisForMoon pta;
    private final FactGeneration factGeneration;
    public ObjCollector(int maxCtxLayer, MoonDataConstructor.MoonDataStructure moonData,
                        FactGeneration factGeneration) {
        this.maxCtxLayer = maxCtxLayer;
        this.moonData = moonData;
        this.partialChecker = new PartialChecker(moonData);
        this.pta = moonData.pta();
        this.callGraph = pta.getCallGraph();
        this.factGeneration = factGeneration;
    }

    public static class ObjCollectionDetails {

        private final Set<Obj> prObjs;
        private final Set<Obj> basePRObjs;
        private final Set<Obj> recurPRObjs;
        private final MultiMap<Obj, Obj> prObjToCtxObj;
        private final List<MultiMap<Obj, STraversalResult>> filteredTravResults;

        public ObjCollectionDetails(Set<Obj> prObjs,
                                    Set<Obj> basePRObjs,
                                    Set<Obj> recurPRObjs,
                                    MultiMap<Obj, Obj> prObjToCtxObj,
                                    List<MultiMap<Obj, STraversalResult>> filteredTravResults) {
            this.prObjs = prObjs;
            this.basePRObjs = basePRObjs;
            this.recurPRObjs = recurPRObjs;
            this.prObjToCtxObj = prObjToCtxObj;
            this.filteredTravResults = filteredTravResults;
        }

        public Set<Obj> prObjs() {
            return prObjs;
        }

        public Set<Obj> basePRObjs() {
            return basePRObjs;
        }

        public Set<Obj> recurPRObjs() {
            return recurPRObjs;
        }

        public MultiMap<Obj, Obj> prObjToCtxObj() {
            return prObjToCtxObj;
        }

        public List<MultiMap<Obj, STraversalResult>> filteredTravResults() {
            return filteredTravResults;
        }
    }

    public ObjCollectionDetails analyze(List<MultiMap<Obj, STraversalResult>> traversalResults) {
        List<MultiMap<Obj, STraversalResult>> filteredTravResults = new ArrayList<>();
        for (int i = 0; i < traversalResults.size(); i++) {
            filteredTravResults.add(new MultiHashMap<>());
        }


        Set<Obj> basePRObjs = new HashSet<>();
        MultiMap<Obj, Obj> prObjToCtxObj = new MultiHashMap<>();

        Set<Obj> potentialPRObjs = new HashSet<>();

        collectbasePRObjs(traversalResults, basePRObjs, prObjToCtxObj, potentialPRObjs, filteredTravResults);
        LabeledGraph<Obj, Field> prObjDepGraph = buildPRObjDepGraph(filteredTravResults, potentialPRObjs);
        Set<Obj> recurPRObjs = collectRecurPRObjs(filteredTravResults, basePRObjs, prObjToCtxObj, prObjDepGraph);

        addCtxForBasePRObjs(traversalResults, basePRObjs, prObjToCtxObj);

        Set<Obj> prObjs = new HashSet<>();
        prObjs.addAll(basePRObjs);
        prObjs.addAll(recurPRObjs);
        int oldSize, newSize;
        while(true){
            oldSize = prObjs.size();
            Set<Obj> redundantObjs = collectRedundantObjs(prObjs, prObjDepGraph);
            prObjs.removeAll(redundantObjs);
            redundantObjs.forEach(o -> {
                basePRObjs.remove(o);
                recurPRObjs.remove(o);
                prObjToCtxObj.remove(o);
            });
            newSize = prObjs.size();
            if(oldSize == newSize){
                break;
            }
        }
        logger.info("[ObjCollector] Collected {} PR objects.", prObjToCtxObj.keySet().size());
        logger.info("[ObjCollector] Base PR objects: {}.", basePRObjs.size());
        logger.info("[ObjCollector] Recursive PR objects: {}.", recurPRObjs.size());
        return new ObjCollectionDetails(prObjs, basePRObjs, recurPRObjs, prObjToCtxObj, filteredTravResults);

    }

    private Set<Obj> collectRedundantObjs(Set<Obj> prObjs, LabeledGraph<Obj, Field> containerGraph) {
        FieldPointsToGraph fieldPointsToGraph = moonData.fieldPointsToGraph();
        Set<Obj> toRemoved = new HashSet<>();
        if (!fieldPointsToGraph.isValid()) return  toRemoved;
        for (Obj matchedObj : prObjs) {
            if (matchedObj.getType() instanceof DoopArrayType) {
                // array obj.
                Set<Obj> pts = fieldPointsToGraph.getFieldPointsTo(matchedObj);
                if (pts.size() <= 1 && pts.stream().noneMatch(prObjs::contains)) {
                    toRemoved.add(matchedObj);
                }
            } else {
                // class obj.
                boolean isRemoved = fieldPointsToGraph.getAllFieldsOf(matchedObj).stream().allMatch(field -> {
                    Set<Obj> pts = fieldPointsToGraph.getFieldPointsTo(matchedObj, field);
                    return pts.size() <= 1 && pts.stream().noneMatch(prObjs::contains);
                });
                if (isRemoved) {
                    toRemoved.add(matchedObj);
                    containerGraph.getOutEdgesOf(matchedObj).forEach(edge -> {
                        Obj to = edge.target();
                        toRemoved.add(to);
                    });
                }
            }
        }
        return toRemoved;
    }



    private void addCtxForBasePRObjs(List<MultiMap<Obj, STraversalResult>> traversalResults,
                                   Set<Obj> basePRObjs,
                                     MultiMap<Obj, Obj> prObjToCtxObj) {
        final boolean[] changed = new boolean[1];
        do {
            changed[0] = false;
            Set<Obj> prObjs = new HashSet<>(basePRObjs);
            for (Obj prObj : prObjs) {
                for (MultiMap<Obj, STraversalResult> traversalResult : traversalResults) {
                    for (STraversalResult sTraversalResult : traversalResult.get(prObj)) {
                        sTraversalResult.getAllNewlyAllocObjs().stream().filter(prObjs::contains)
                                .forEach(o -> 
                                    prObjToCtxObj.get(o).forEach((k2) -> 
                                        changed[0] |= prObjToCtxObj.put(prObj, k2)
                                )
                        );
                    }
                }
            }
        }while (changed[0]);
    }

        private Set<Obj> collectRecurPRObjs(List<MultiMap<Obj, STraversalResult>> traversalResults,
                                                  Set<Obj> basePRObjs, MultiMap<Obj, Obj> prObjToCtxObj,
                                                  LabeledGraph<Obj, Field> prObjDepGraph) {
        if(Moon.enableRecursivePRObjs){
            Set<Obj> recurPRObjs = new HashSet<>();

            Set<Obj> wrapperObjs = collectWrapperContainerPRObjs(prObjDepGraph, basePRObjs, prObjToCtxObj);
            recurPRObjs.addAll(wrapperObjs);
            if(maxCtxLayer == 2){
                Set<Obj> allocatorObjs = collectAllocatorContainersFor3obj(basePRObjs, recurPRObjs, traversalResults, prObjToCtxObj);
                Set<Obj> wrapperOfAllocObjs = collectWrapperContainerPRObjs(prObjDepGraph, allocatorObjs, prObjToCtxObj);
                recurPRObjs.addAll(allocatorObjs);
                recurPRObjs.addAll(wrapperOfAllocObjs);
            }
            return recurPRObjs;
        }else{
            return new HashSet<>();
        }
    }

    private Set<Obj> collectAllocatorContainersFor3obj(Set<Obj> basePRObjs, Set<Obj> recurPRObjs, List<MultiMap<Obj, STraversalResult>> traversalResults,
                                                                              MultiMap<Obj, Obj> prObjToCtxObj) {
        Set<Obj> allocPRObjs = new HashSet<>();
        for (Obj basePRObj : basePRObjs) {
            for (MultiMap<Obj, STraversalResult> traversalResult : traversalResults) {
                for (STraversalResult resultOfVarTrace : traversalResult.get(basePRObj)) {
                    Set<Obj> firstLayerCtxObjs = new HashSet<>(resultOfVarTrace.getMatchedCtxObjsOfParam(1));
                    Set<Obj> secondLayerCtxObjs = new HashSet<>(resultOfVarTrace.getMatchedCtxObjsOfParam(2));
                    if (firstLayerCtxObjs.isEmpty() || secondLayerCtxObjs.isEmpty()) {
                        continue;
                    }
                    for (Obj firstLayerCtxObj : firstLayerCtxObjs) {
                        Collection<Obj> allocatorsOfFirstLayerCtxObjs = moonData.oag().predsOf(firstLayerCtxObj);
                        Method method = pta.methodOf(firstLayerCtxObj);
                        boolean l1StaticallyAllocated = method != null && method.isStatic();
                        boolean encapsulatedPattern = Util.haveOverlap(allocatorsOfFirstLayerCtxObjs, secondLayerCtxObjs);
                        if (l1StaticallyAllocated || encapsulatedPattern) {
                            if(partialChecker.check(firstLayerCtxObj, true)){
                                allocPRObjs.add(firstLayerCtxObj);
                                factGeneration.recordDistCtx(firstLayerCtxObj);
                                for (Obj secondLayerCtxObj : secondLayerCtxObjs) {
                                    prObjToCtxObj.put(basePRObj, firstLayerCtxObj);
                                    prObjToCtxObj.put(firstLayerCtxObj, secondLayerCtxObj);
                                }
                                if(l1StaticallyAllocated){
                                        for(Obj l2CtxObj: moonData.oag().predsOf(firstLayerCtxObj)){
                                            prObjToCtxObj.put(basePRObj, firstLayerCtxObj);
                                            prObjToCtxObj.put(firstLayerCtxObj, l2CtxObj);
                                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        return allocPRObjs;
    }

    private Set<Obj> collectWrapperContainerPRObjs(LabeledGraph<Obj, Field> containerGraph, Set<Obj> basePRObjs,
                                                                          MultiMap<Obj, Obj> prObjToCtxObj) {
        Set<Obj> wrapperPRObjs = new HashSet<>();
        Set<Obj> nodes = new HashSet<>(containerGraph.getNodes());
        nodes.retainAll(basePRObjs);
        Queue<Obj> queue = new ArrayDeque<>(nodes);
        int size = queue.size();
        Queue<Integer> depthQueue = new ArrayDeque<>(Collections.nCopies(size, 0));
        Set<Obj> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            Obj current = queue.remove();
            int depth = depthQueue.element();
            if (!visited.contains(current)) {
                visited.add(current);
                if (depth < maxCtxLayer) {
                    // Push unvisited successors onto the queue
                    for (LabeledGraph<Obj, Field>.LabelEdge outEdge : containerGraph.getOutEdgesOf(current)) {
                        Obj neighbor = outEdge.target();
                        if (!visited.contains(neighbor) && !basePRObjs.contains(neighbor) && !wrapperPRObjs.contains(neighbor)) {
                            boolean added;
                            Method inMethod = pta.methodOf(current);
                            if(Moon.enableMoonLight && inMethod.isStatic()){
                                added = callGraph.connectedStaticMtds(inMethod, pta.methodOf(neighbor));
                            }else{
                                added = true;
                            }

                            if(added){
                                factGeneration.recordDistCtx(neighbor);
                                queue.add(neighbor);
                                depthQueue.add(depth + 1);
                                wrapperPRObjs.add(neighbor);
                                prObjToCtxObj.get(current).forEach((k2) -> prObjToCtxObj.put(neighbor, k2));
                            }

                        }
                    }
                }
            }
        }
        return wrapperPRObjs;
    }

    private LabeledGraph<Obj, Field> buildPRObjDepGraph(List<MultiMap<Obj, STraversalResult>> traversalResults, Set<Obj> potentialPRObjs) {
        DirectedGraph<Obj> oag = moonData.oag();
        LabeledGraph<Obj, Field> objDepGraph = new LabeledGraph<>();
        for (Obj nonInnerContainerObj : potentialPRObjs) {

            for (MultiMap<Obj, STraversalResult> traversalResult : traversalResults) {
                for (STraversalResult resultOfVarTrace : traversalResult.get(nonInnerContainerObj)) {
                    for (int layer = 0; layer < resultOfVarTrace.getRecordSize(); layer++) {
                        if (layer > maxCtxLayer) break;
                        Set<Obj> newlyAllocObjs = resultOfVarTrace.getNewlyAllocObjs(layer);
                        for (Obj newlyAllocObj : newlyAllocObjs) {
                            if (newlyAllocObj.equals(nonInnerContainerObj)) continue;
                            Collection<Obj> allocatorOfNewlyAlloc = oag.predsOf(newlyAllocObj);
                            Collection<Obj> allocatorOfNonInner = oag.predsOf(nonInnerContainerObj);
                            if (Util.haveOverlap(allocatorOfNonInner, allocatorOfNewlyAlloc)
                                    &&
                                    !allocatorOfNewlyAlloc.contains(nonInnerContainerObj)
                            ) {
                                objDepGraph.addEdge(newlyAllocObj, nonInnerContainerObj, resultOfVarTrace.getField());
                            }
                        }
                    }
                }
            }
        }
        return LabeledGraph.unmodifiableGraph(objDepGraph);
    }

    private void collectbasePRObjs(List<MultiMap<Obj, STraversalResult>> traversalResults, Set<Obj> basePRObjs,
                                   MultiMap<Obj, Obj> prObjToCtxObj,
                                   Set<Obj> potentialPRObjs,
                                    List<MultiMap<Obj, STraversalResult>> filteredTravRetsPerLayer) {
        for (int idx = 0; idx < traversalResults.size(); idx++) {
            MultiMap<Obj, STraversalResult> filteredTravRets = filteredTravRetsPerLayer.get(idx);
            int checkLayer = idx + 1;

            MultiMap<Obj, STraversalResult> travResultLayer = traversalResults.get(idx);
            for (Obj obj : travResultLayer.keySet()) {
                if (!moonData.containers().contains(obj)) {
                    continue;
                }

                factGeneration.recordContainerObj(obj);
                boolean metParamWhenAllocated = travResultLayer.get(obj).stream().anyMatch(STraversalResult::isMetParamOfAllocatedMethod);
                if (!partialChecker.check(obj, metParamWhenAllocated)) continue;
                factGeneration.recordPartial(obj);
                for (STraversalResult STraversalResult : travResultLayer.get(obj)) {

                    Set<Obj> ctxObjs = STraversalResult.ctxObjsOnLayerOf(checkLayer);
                    if (!ctxObjs.isEmpty()) {
                        filteredTravRets.put(obj, STraversalResult);
                        factGeneration.recordDistObj(obj);

                        basePRObjs.add(obj);
                        if (checkLayer == 2) { // checklayer will be 2 only if the obj has exactly one allcator.
                            Collection<Obj> directAllocators = moonData.oag().predsOf(obj);
                            if (directAllocators.size() != 1)
                                throw new RuntimeException("should have exact one allocator.");
                            Obj directAllocator = directAllocators.iterator().next();
                            for (Obj ctxObj : ctxObjs) {
                                prObjToCtxObj.put(obj, directAllocator);
                            }
                        } else if (checkLayer == 1) {
                            for (Obj ctxObj : ctxObjs) {
                                prObjToCtxObj.put(obj, ctxObj);
                            }
                        } else {
                            throw new RuntimeException("Unexpected checkLayer " + checkLayer);
                        }
                    } else if (Moon.enableRecursivePRObjs && STraversalResult.hasNewlyAllocObjs()) {
                        potentialPRObjs.add(obj);
                        filteredTravRets.put(obj, STraversalResult);
                    }
                }
            }
        }
        
    }
}
