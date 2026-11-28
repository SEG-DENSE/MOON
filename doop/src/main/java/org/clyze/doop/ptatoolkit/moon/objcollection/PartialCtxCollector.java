package org.clyze.doop.ptatoolkit.moon.objcollection;



import org.clyze.doop.ptatoolkit.moon.doop.DoopCallGraph;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.factgen.FactGeneration;
import org.clyze.doop.ptatoolkit.moon.graph.VFGNode;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.support.UnionFind;
import org.clyze.doop.ptatoolkit.moon.traversal.STraversalResult;
import org.clyze.doop.ptatoolkit.moon.traversal.TravHelper;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyHashMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiHashMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiMap;

import java.util.*;
import java.util.stream.Collectors;


public class PartialCtxCollector {


    private final MoonDataConstructor.MoonDataStructure moonData;
    private final ObjCollector.ObjCollectionDetails collectionDetails;
    private final int maxMatchLayer;
    
    
    private final DoopPointsToAnalysisForMoon pta;
    private final TravHelper helper;
    private final DoopCallGraph callGraph;
    private final FactGeneration factGeneration;
    public PartialCtxCollector(MoonDataConstructor.MoonDataStructure moonData, ObjCollector.ObjCollectionDetails collectionDetails,
                               int maxMatchLayer, FactGeneration factGeneration){
        this.moonData = moonData;
        this.pta = moonData.pta();
        this.collectionDetails = collectionDetails;
        this.maxMatchLayer = maxMatchLayer;
        this.helper = new TravHelper(moonData, maxMatchLayer, pta);
        callGraph = pta.getCallGraph();
        this.factGeneration = factGeneration;
    }

    
    


    public MultiMap<Obj, Obj> analyze(){
        // delete base pr objects with large number of contexts.
        DoopPointsToAnalysisForMoon pta = moonData.pta();
        org.clyze.doop.ptatoolkit.util.graph.DirectedGraph<Obj> oag = moonData.oag();
        MultiMap<Obj, Obj> prObjToCtxObj = collectionDetails.prObjToCtxObj();
        Set<Obj> basePRObjs = collectionDetails.basePRObjs();
        Set<Obj> recurPRObjs = collectionDetails.recurPRObjs();
        List<MultiMap<Obj, STraversalResult>> filteredTravResults = collectionDetails.filteredTravResults();
        MultiMap<Obj, Obj> objToRemovedCtx = new MultiHashMap<>();

        MultiMap<Obj, Obj> filteredPRObjToCtxs = new MultiHashMap<>();

        for(Obj obj: recurPRObjs) {
            prObjToCtxObj.get(obj).forEach((k2) -> filteredPRObjToCtxs.put(obj, k2));
        }

        for (Obj obj: basePRObjs) {
            if (obj.getType() instanceof DoopArrayType) {
                prObjToCtxObj.get(obj).forEach((k2) -> filteredPRObjToCtxs.put(obj, k2));
                continue;
            }



            Set<Obj> ctxObjsOnLayer1 = new HashSet<>();
            TwoKeyMultiMap<Field, Obj, Obj> precisionIrrLayer1CtxToParamPts = new TwoKeyMultiHashMap<>();
            for (int idx = 0; idx < maxMatchLayer; idx++) {
                MultiMap<Obj, STraversalResult> traversalResultPerCheckLayer = filteredTravResults.get(idx);
                int checkLayer = 1;
                for (STraversalResult travResult : traversalResultPerCheckLayer.get(obj)) {
                    List<List<MultiMap<VFGVarNode, VFGNode>>> matchedLayerOfPassingArgsOfNonStatic = travResult.getMatchedLayerOfPassingArgsOfNonStatic();
                    List<List<MultiMap<VFGVarNode, VFGNode>>> matchedLayerOfPassingArgsOfStatic = travResult.getMatchedLayerOfPassingArgsOfStatic();
                    Field field = travResult.getField();
                    ctxObjsOnLayer1.addAll(travResult.ctxObjsOnLayerOf(checkLayer));
                    List<MultiMap<VFGVarNode, VFGNode>> nonStaticArgList = matchedLayerOfPassingArgsOfNonStatic.get(checkLayer);
                    List<MultiMap<VFGVarNode, VFGNode>> staticArgList = matchedLayerOfPassingArgsOfStatic.get(checkLayer);
                    boolean excluded = true;
                    if((nonStaticArgList == null || nonStaticArgList.isEmpty()) && (staticArgList == null || staticArgList.isEmpty())){
                        excluded = travResult.getMatchedCtxObjsOfThis(checkLayer).isEmpty();
                    }else if(staticArgList != null && !staticArgList.isEmpty()) {
                        excluded = false;
                    }else{
                        List<VFGNode> passingArgsOfAllMtds = nonStaticArgList.stream()
                                .filter(l -> l != null && !l.isEmpty())
                                .map(MultiMap::values).flatMap(Collection::stream).collect(Collectors.toList());

                        Set<Obj> inPTSofAllArgs = passingArgsOfAllMtds.stream().map(helper::reachingPTS).flatMap(Set::stream).collect(Collectors.toSet());
                        Set<Obj> basePRObjsInInPts = new HashSet<>(inPTSofAllArgs);
                        basePRObjsInInPts.retainAll(basePRObjs);

                        if(basePRObjsInInPts.stream().anyMatch(o -> o.getType().equals(obj.getType()))){
                            excluded = false;
                        }
                        if(passingArgsOfAllMtds.size() <= 1){
                            excluded = false;
                        }
                    }


                    if(excluded){
                        if(nonStaticArgList != null && !nonStaticArgList.isEmpty()){
                            Set<Obj> layer1ctxObjs = travResult.ctxObjsOnLayerOf(checkLayer); // checkLayer always will be 1 here
                            for (MultiMap<VFGVarNode, VFGNode> paramToArgs : nonStaticArgList) {
                                for (VFGVarNode param : paramToArgs.keySet()) {
                                    for (VFGNode arg : paramToArgs.get(param)) {
                                        if(arg instanceof VFGVarNode ){
                                            VFGVarNode argVar = (VFGVarNode) arg;
                                            if (pta.methodOf(argVar.getVar()).isStatic()) continue;
                                            Set<VFGVarNode> recvVars = callGraph.getRecvValueOfArgToParam(argVar, param);
                                            for (VFGVarNode recvVar : recvVars) {
                                                Set<Obj> recvObjsAsCtx = helper.reachingPTS(recvVar).stream()
                                                        .filter(layer1ctxObjs::contains).collect(Collectors.toSet());
                                                if(helper.checkIfThis(recvVar)) {
                                                }else{
                                                    recvObjsAsCtx.forEach(
                                                            recvObj -> {
                                                                helper.reachingPTS(argVar)
                                                                        .forEach(o -> precisionIrrLayer1CtxToParamPts.put(field, recvObj, o));
                                                            }
                                                    );
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // take intersection of toBeEliminatedCtxPartitions
            Set<Obj> toBeRemovedCtxOverAllF = new HashSet<>();

            List<Set<Obj>> toBeRmvCtxPerF = new ArrayList<>();
            for (Field field : precisionIrrLayer1CtxToParamPts.keySet()) {
                MultiMap<Obj, Obj> ctxObjToParamPtsPerF = precisionIrrLayer1CtxToParamPts.get(field);
                if (ctxObjToParamPtsPerF.isEmpty()) continue;
                int totalPts = 0;
                Set<Obj> largestPtsPartition = Collections.emptySet();
                for (Set<Obj> partition : getPartitions(ctxObjToParamPtsPerF).values()) {
                    if(partition.size() <= 1) continue;
                    int size = partition.stream().map(ctxObj -> precisionIrrLayer1CtxToParamPts.get(field, ctxObj).size()).reduce(0, Integer::sum);
                    if(size > totalPts){
                        totalPts = size;
                        largestPtsPartition = partition;
                    }else if(size == totalPts){
                        // tie-breaker: choose the larger partition
                        if(partition.size() > largestPtsPartition.size()){
                            largestPtsPartition = partition;
                        }
                    }
                }
                toBeRmvCtxPerF.add(largestPtsPartition);
            }

            if(toBeRmvCtxPerF.stream().noneMatch(Set::isEmpty)){
                for (Set<Obj> partitionPerF : toBeRmvCtxPerF.stream().sorted(Comparator.comparingInt(Set::size)).collect(Collectors.toList())) {
                    if(toBeRemovedCtxOverAllF.isEmpty()){
                        toBeRemovedCtxOverAllF.addAll(partitionPerF);
                    }else{
                        toBeRemovedCtxOverAllF.retainAll(partitionPerF);
                    }
                }
            }


            toBeRemovedCtxOverAllF.forEach(ctxObj -> {
                factGeneration.recordRemovedCtx(obj, ctxObj);
                objToRemovedCtx.put(obj, ctxObj);
            });
            for (Obj ctxObj : ctxObjsOnLayer1) {
                if(!toBeRemovedCtxOverAllF.contains(ctxObj)){
                    filteredPRObjToCtxs.put(obj, ctxObj);
                }
            }
        }

        addCtxForBasePRObjs(filteredTravResults, basePRObjs, recurPRObjs, filteredPRObjToCtxs);

        return filteredPRObjToCtxs;
    }



    private <T> Map<T, Set<T>> getPartitions(MultiMap<T, T> map) {
        MultiMap<T, T> invertedMap = new MultiHashMap<>();

        for (T key : map.keySet()) {
            for (T value : map.get(key)) {
                invertedMap.put(value, key);
            }
        }

        TwoKeyMap<T, T, Integer> overlap = new TwoKeyHashMap<>();

        for (T v : invertedMap.keySet()) {
            Set<T> keys = invertedMap.get(v);
            List<T> keyList = keys.stream().collect(Collectors.toList());
            for (int i = 0; i < keyList.size(); i++) {
                for (int j = i + 1; j < keyList.size(); j++) {
                    T key1 = keyList.get(i);
                    T key2 = keyList.get(j);
                    Integer count = overlap.get(key1, key2);
                    if (count == null) {
                        overlap.put(key1, key2, 1);
                    } else {
                        overlap.put(key1, key2, count + 1);
                    }
                }
            }
        }



        UnionFind<T> uf = new UnionFind<>();


        for (T k1 : overlap.keySet()) {
            overlap.get(k1).forEach((k2, v) -> {
                Set<T> s1 = map.get(k1);
                Set<T> s2 = map.get(k2);
                int smallSize = Math.min(s1.size(), s2.size());
                int largeSize = Math.max(s1.size(), s2.size());
                double threshold = largeSize > 100 ? 0.5 : 0.9;
                if ((double) smallSize / (double) largeSize >= threshold && v >= Math.min(largeSize * threshold, 100)) {
                    uf.union(k1, k2);
                }
            });
        }


        return uf.getDisjointSets();

    }


    private void addCtxForBasePRObjs(List<MultiMap<Obj, STraversalResult>> traversalResults, Set<Obj> basePRObjs,
                                     Set<Obj> recurPRObjs,
                                     MultiMap<Obj, Obj> prObjToCtxs) {

        DirectedGraph<Obj> oag = moonData.oag();
        final boolean[] changed = new boolean[1];
        do {
            changed[0] = false;
            Set<Obj> prObjs = new HashSet<>(basePRObjs);
            prObjs.addAll(recurPRObjs);
            for (Obj prObj : prObjs) {
                for (MultiMap<Obj, STraversalResult> traversalResult : traversalResults) {
                    for (STraversalResult sTraversalResult : traversalResult.get(prObj)) {
                        sTraversalResult.getAllNewlyAllocObjs().stream()
                                .filter(o -> {

                                    if(!prObjs.contains(o)) return false;
                                    if(Collections.disjoint(oag.predsOf(prObj), oag.predsOf(o))) return false;

                                    Method oM = pta.methodOf(o);
                                    if(oM.isStatic()){
                                        return callGraph.connectedStaticMtds(oM, pta.methodOf(prObj));
                                    }
                                    return true;

                                })
                                .forEach(o ->
                                    prObjToCtxs.get(o).forEach((k2) ->
                                        changed[0] |= prObjToCtxs.put(prObj, k2)
                                    ));
                    }
                }
            }
        }while (changed[0]);
    }

}
