package qilin.pta.toolkits.moon.ObjCollection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pascal.taie.collection.Maps;
import pascal.taie.collection.MultiMap;
import pascal.taie.collection.Sets;
import pascal.taie.collection.TwoKeyMultiMap;
import qilin.core.builder.MethodCallDetail;
import qilin.core.pag.AllocNode;
import qilin.core.pag.Node;
import qilin.pta.toolkits.moon.Support.ContainerCollector;
import qilin.pta.toolkits.moon.Traversal.Obj.STraversalResult;
import qilin.pta.toolkits.moon.Graph.LabeledGraph;
import qilin.pta.toolkits.moon.Moon;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import soot.ArrayType;
import soot.SootMethod;
import soot.jimple.spark.pag.SparkField;

import java.util.*;

public class ObjCollector {
    public static final Logger logger = LoggerFactory.getLogger(ObjCollector.class);
    private final int maxCtxLayer;
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final PartialChecker partialChecker;

    public static final Object placeCtxObj = new Object();
    private final MethodCallDetail mcd = MethodCallDetail.v();
    public ObjCollector(int maxCtxLayer, MoonDataConstructor.MoonDataStructure moonData) {
        this.maxCtxLayer = maxCtxLayer;
        this.moonData = moonData;
        this.partialChecker = new PartialChecker(moonData);
    }

    public record ObjCollectionDetails(Set<AllocNode> prObjs, Set<AllocNode> basePRObjs,
                                       Set<AllocNode> recurPRObjs, TwoKeyMultiMap<Object, Object, Object> prObjToCtxs,
                                       List<MultiMap<AllocNode, STraversalResult>> filteredTravResults){}
    public ObjCollectionDetails analyze(List<MultiMap<AllocNode, STraversalResult>> traversalResults) {
        List<MultiMap<AllocNode, STraversalResult>> filteredTravResults = new ArrayList<>();
        for (int i = 0; i < traversalResults.size(); i++) {
            filteredTravResults.add(Maps.newMultiMap());
        }


        Set<AllocNode> basePRObjs = Sets.newSet();
        TwoKeyMultiMap<Object, Object, Object> prObjToCtxs = Maps.newTwoKeyMultiMap();

        Set<AllocNode> potentialPRObjs = Sets.newSet();

        collectbasePRObjs(traversalResults, basePRObjs, prObjToCtxs, potentialPRObjs, filteredTravResults);
        var prObjDepGraph = buildPRObjDepGraph(filteredTravResults, potentialPRObjs);
        var recurPRObjs = collectRecurPRObjs(filteredTravResults, basePRObjs, prObjToCtxs, prObjDepGraph);

        addCtxForBasePRObjs(traversalResults, basePRObjs, prObjToCtxs);

        Set<AllocNode> prObjs = Sets.newSet();
        prObjs.addAll(basePRObjs);
        prObjs.addAll(recurPRObjs);
        int oldSize, newSize;
        while(true){
            oldSize = prObjs.size();
            var redundantObjs = collectRedundantObjs(prObjs, prObjDepGraph);
            prObjs.removeAll(redundantObjs);
            redundantObjs.forEach(o -> {
                basePRObjs.remove(o);
                recurPRObjs.remove(o);
                prObjToCtxs.removeAll(o.getNewExpr());
            });
            newSize = prObjs.size();
            if(oldSize == newSize){
                break;
            }
        }
        logger.info("[ObjCollector] Collected {} PR objects.", prObjToCtxs.keySet().size());
        logger.info("[ObjCollector] Base PR objects: {}.", basePRObjs.size());
        logger.info("[ObjCollector] Recursive PR objects: {}.", recurPRObjs.size());
        return new ObjCollectionDetails(prObjs, basePRObjs, recurPRObjs, prObjToCtxs, filteredTravResults);

    }

    private Set<AllocNode> collectRedundantObjs(Set<AllocNode> prObjs, LabeledGraph<AllocNode, SparkField> containerGraph) {
        var fieldPointsToGraph = moonData.fieldPointsToGraph();
        Set<AllocNode> toRemoved = Sets.newSet();
        for (AllocNode matchedObj : prObjs) {
            if (matchedObj.getType() instanceof ArrayType) {
                // array obj.
                Set<AllocNode> pts = fieldPointsToGraph.getFieldPointsTo(matchedObj);
                if (pts.size() <= 1 && pts.stream().noneMatch(prObjs::contains) && !ContainerCollector.qilinHack(matchedObj)) {
                    toRemoved.add(matchedObj);
                }
            }
            else  {
                // class obj.
                boolean isRemoved = fieldPointsToGraph.getAllFieldsOf(matchedObj).stream().allMatch(field -> {
                    Set<AllocNode> pts = fieldPointsToGraph.getFieldPointsTo(matchedObj, field);
                    return pts.size() <= 1 && pts.stream().noneMatch(prObjs::contains);
                });
                if (isRemoved) {
                    toRemoved.add(matchedObj);
                    containerGraph.getOutEdgesOf(matchedObj).forEach(edge -> {
                        AllocNode to = edge.target();
                        toRemoved.add(to);
                    });
                }
            }
        }
        return toRemoved;
    }



    private void addCtxForBasePRObjs(List<MultiMap<AllocNode, STraversalResult>> traversalResults,
                                     Set<AllocNode> basePRObjs,
                                     TwoKeyMultiMap<Object, Object, Object> prObjToCtxs) {
        int size;
        do {
            size = prObjToCtxs.size();
            Set<AllocNode> prObjs = Sets.newSet(basePRObjs);
            for (AllocNode prObj : prObjs) {
                for (MultiMap<AllocNode, STraversalResult> traversalResult : traversalResults) {
                    for (STraversalResult sTraversalResult : traversalResult.get(prObj)) {
                        var newlyAllocObjs = sTraversalResult.getAllNewlyAllocObjs();
                        if (newlyAllocObjs.isEmpty()) continue;
                        newlyAllocObjs.stream().filter(prObjs::contains).forEach(
                                o -> {
                                    MultiMap<Object, Object> map = prObjToCtxs.get(o.getNewExpr());
                                    for (Object k2 : map.keySet()) {
                                        for (Object v : map.get(k2)) {
                                            prObjToCtxs.put(prObj.getNewExpr(), k2, v);
                                        }
                                    }
                                }
                        );
                    }
                }
            }
        }while (prObjToCtxs.size() != size);
    }

    private Set<AllocNode> collectRecurPRObjs(List<MultiMap<AllocNode, STraversalResult>> traversalResults,
                                              Set<AllocNode> basePRObjs, TwoKeyMultiMap<Object, Object, Object> prObjToCtxs,
                                              LabeledGraph<AllocNode, SparkField> prObjDepGraph) {
        if(Moon.enableRecursivePRObjs){
            Set<AllocNode> recurPRObjs = Sets.newSet();

            Set<AllocNode> wrapperObjs = collectWrapperContainerPRObjs(prObjDepGraph, basePRObjs, prObjToCtxs);
            recurPRObjs.addAll(wrapperObjs);
            if(maxCtxLayer == 2){
                var allocatorObjs = collectAllocatorContainersFor3obj(basePRObjs, recurPRObjs, traversalResults, prObjToCtxs);
                var wrapperOfAllocObjs = collectWrapperContainerPRObjs(prObjDepGraph, allocatorObjs, prObjToCtxs);
                recurPRObjs.addAll(allocatorObjs);
                recurPRObjs.addAll(wrapperOfAllocObjs);
            }
            return recurPRObjs;
        }else{
            return Sets.newSet();
        }
    }

    private Set<AllocNode> collectAllocatorContainersFor3obj(Set<AllocNode> basePRObjs, Set<AllocNode> recurPRObjs, List<MultiMap<AllocNode, STraversalResult>> traversalResults,
                                                             TwoKeyMultiMap<Object, Object, Object> prObjToCtxs) {
        Set<AllocNode> allocPRObjs = Sets.newSet();
        for (AllocNode basePRObj : basePRObjs) {
            for (MultiMap<AllocNode, STraversalResult> traversalResult : traversalResults) {
                for (STraversalResult resultOfVarTrace : traversalResult.get(basePRObj)) {
                    Set<AllocNode> firstLayerCtxObjs = Sets.newSet(resultOfVarTrace.getMatchedCtxObjsOfParam(1));
                    Set<AllocNode> secondLayerCtxObjs = Sets.newSet(resultOfVarTrace.getMatchedCtxObjsOfParam(2));
                    if (firstLayerCtxObjs.isEmpty() || secondLayerCtxObjs.isEmpty()) {
                        continue;
                    }
                    for (AllocNode firstLayerCtxObj : firstLayerCtxObjs) {
                        Set<AllocNode> allocatorsOfFirstLayerCtxObjs = moonData.oag().getPredsOf(firstLayerCtxObj);
                        boolean l1StaticallyAllocated = firstLayerCtxObj.getMethod() != null && firstLayerCtxObj.getMethod().isStatic();
                        boolean encapsulatedPattern = Sets.haveOverlap(allocatorsOfFirstLayerCtxObjs, secondLayerCtxObjs);
                        if (l1StaticallyAllocated || encapsulatedPattern) {
                            if(partialChecker.check(firstLayerCtxObj, true)){
                                allocPRObjs.add(firstLayerCtxObj);

                                for (AllocNode secondLayerCtxObj : secondLayerCtxObjs) {
                                    prObjToCtxs.put(basePRObj.getNewExpr(), firstLayerCtxObj.getNewExpr(), secondLayerCtxObj.getNewExpr());
                                    prObjToCtxs.put(firstLayerCtxObj.getNewExpr(), secondLayerCtxObj.getNewExpr(), placeCtxObj);
                                }
                                if(l1StaticallyAllocated){
                                    for(AllocNode l2CtxObj: moonData.oag().getPredsOf(firstLayerCtxObj)){
                                        prObjToCtxs.put(basePRObj.getNewExpr(), firstLayerCtxObj.getNewExpr(), l2CtxObj.getNewExpr());
                                        prObjToCtxs.put(firstLayerCtxObj.getNewExpr(), l2CtxObj.getNewExpr(), placeCtxObj);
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

    private Set<AllocNode> collectWrapperContainerPRObjs(LabeledGraph<AllocNode, SparkField> containerGraph, Set<AllocNode> basePRObjs,
                                                         TwoKeyMultiMap<Object, Object, Object> prObjToCtxs) {
        Set<AllocNode> wrapperPRObjs = Sets.newSet();
        Set<AllocNode> nodes = Sets.newSet(containerGraph.getNodes());
        nodes.retainAll(basePRObjs);
        Queue<AllocNode> queue = new ArrayDeque<>(nodes);
        int size = queue.size();
        Queue<Integer> depthQueue = new ArrayDeque<>(Collections.nCopies(size, 0));
        Set<AllocNode> visited = Sets.newSet();
        while (!queue.isEmpty()) {
            AllocNode current = queue.remove();
            int depth = depthQueue.element();
            if (!visited.contains(current)) {
                visited.add(current);
                if (depth < maxCtxLayer) {
                    // Push unvisited successors onto the queue
                    for (LabeledGraph<AllocNode, SparkField>.LabelEdge outEdge : containerGraph.getOutEdgesOf(current)) {
                        AllocNode neighbor = outEdge.target();
                        if (!visited.contains(neighbor) && !basePRObjs.contains(neighbor) && !wrapperPRObjs.contains(neighbor)) {
                            boolean added;
                            if(Moon.enableMoonLight && current.getMethod().isStatic()){
                                added = mcd.connectedStaticMtds(current.getMethod(), neighbor.getMethod());
                            }else{
                                added = true;
                            }

                            if(added){

                                queue.add(neighbor);
                                depthQueue.add(depth + 1);
                                wrapperPRObjs.add(neighbor);
                                prObjToCtxs.get(current.getNewExpr()).forEach((k2,v) -> prObjToCtxs.put(neighbor.getNewExpr(), k2, v));
                            }

                        }
                    }
                }
            }
        }
        return wrapperPRObjs;
    }

    private LabeledGraph<AllocNode, SparkField> buildPRObjDepGraph(List<MultiMap<AllocNode, STraversalResult>> traversalResults, Set<AllocNode> potentialPRObjs) {
        var oag = moonData.oag();
        LabeledGraph<AllocNode, SparkField> objDepGraph = new LabeledGraph<>();
        for (AllocNode nonInnerContainerObj : potentialPRObjs) {

            for (MultiMap<AllocNode, STraversalResult> traversalResult : traversalResults) {
                for (STraversalResult resultOfVarTrace : traversalResult.get(nonInnerContainerObj)) {
                    for (int layer = 0; layer < resultOfVarTrace.getRecordSize(); layer++) {
                        if (layer > maxCtxLayer) break;
                        Set<AllocNode> newlyAllocObjs = resultOfVarTrace.getNewlyAllocObjs(layer);
                        for (AllocNode newlyAllocObj : newlyAllocObjs) {
                            if (newlyAllocObj.equals(nonInnerContainerObj)) continue;
                            Set<AllocNode> allocatorOfNewlyAlloc = oag.getPredsOf(newlyAllocObj);
                            Set<AllocNode> allocatorOfNonInner = oag.getPredsOf(nonInnerContainerObj);
                            if (Sets.haveOverlap(allocatorOfNonInner, allocatorOfNewlyAlloc)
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

    private void collectbasePRObjs(List<MultiMap<AllocNode, STraversalResult>> traversalResults, Set<AllocNode> basePRObjs,
                                   TwoKeyMultiMap<Object, Object, Object> prObjToCtxs,
                                   Set<AllocNode> potentialPRObjs,
                                   List<MultiMap<AllocNode, STraversalResult>> filteredTravRetsPerLayer) {
        for (int idx = 0; idx < traversalResults.size(); idx++) {
            var filteredTravRets = filteredTravRetsPerLayer.get(idx);
            int checkLayer = idx + 1;

            var travResultLayer = traversalResults.get(idx);
            for (AllocNode obj : travResultLayer.keySet()) {
                if (!moonData.containers().contains(obj)) {
                    continue;
                }
                boolean metParamWhenAllocated = travResultLayer.get(obj).stream().anyMatch(STraversalResult::isMetParamOfAllocatedMethod);
                if (!partialChecker.check(obj, metParamWhenAllocated)) continue;
                for (STraversalResult STraversalResult : travResultLayer.get(obj)) {

                    var ctxObjs = STraversalResult.ctxObjsOnLayerOf(checkLayer);
                    if (!ctxObjs.isEmpty()) {
                        filteredTravRets.put(obj, STraversalResult);
                        basePRObjs.add(obj);
                        if (checkLayer == 2) { // checklayer will be 2 only if the obj has exactly one allcator.
                            var directAllocators = moonData.oag().getPredsOf(obj);
                            if (directAllocators.size() != 1)
                                throw new RuntimeException("should have exact one allocator.");
                            Object directAllocatorExpr = directAllocators.iterator().next().getNewExpr();
                            for (AllocNode ctxObj : ctxObjs) {
                                prObjToCtxs.put(obj.getNewExpr(), directAllocatorExpr, ctxObj.getNewExpr());
                            }
                        } else if (checkLayer == 1) {
                            for (AllocNode ctxObj : ctxObjs) {
                                prObjToCtxs.put(obj.getNewExpr(), ctxObj.getNewExpr(), placeCtxObj);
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
