package qilin.pta.toolkits.moon.ObjCollection;

import pascal.taie.collection.*;
import qilin.core.builder.MethodCallDetail;
import qilin.core.pag.*;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import qilin.pta.toolkits.moon.Support.PtrSetCache;
import qilin.pta.toolkits.moon.Traversal.Obj.STraversalResult;
import qilin.pta.toolkits.moon.Traversal.TravHelper;
import qilin.util.collect.UnionFind;
import soot.ArrayType;
import soot.SootMethod;
import soot.Value;
import soot.jimple.spark.pag.SparkField;

import java.util.*;
import java.util.stream.Collectors;

import static qilin.pta.toolkits.moon.ObjCollection.ObjCollector.placeCtxObj;

public class PartialCtxCollector {


    private final MoonDataConstructor.MoonDataStructure moonData;
    private final ObjCollector.ObjCollectionDetails collectionDetails;
    private final int maxMatchLayer;
    private final PAG pag;
    private final PtrSetCache ptrSetCache;
    private final MethodCallDetail methodCallDetail = MethodCallDetail.v();
    private final TravHelper helper;
    public PartialCtxCollector(MoonDataConstructor.MoonDataStructure moonData, ObjCollector.ObjCollectionDetails collectionDetails, int maxMatchLayer){
        this.moonData = moonData;
        this.pag = moonData.pag();
        this.ptrSetCache = moonData.ptrSetCache();
        this.collectionDetails = collectionDetails;
        this.maxMatchLayer = maxMatchLayer;
        this.helper = new TravHelper(moonData, maxMatchLayer);
    }



    public TwoKeyMultiMap<Object, Object, Object> analyze(){
        var prObjToCtxs = collectionDetails.prObjToCtxs();
        var basePRObjs = collectionDetails.basePRObjs();
        var recurPRObjs = collectionDetails.recurPRObjs();
        var filteredTravResults = collectionDetails.filteredTravResults();
        MultiMap<Object, Object> objToRemovedCtx = Maps.newMultiMap();

        TwoKeyMultiMap<Object, Object, Object> filteredPRObjToCtxs = Maps.newTwoKeyMultiMap();

        for(AllocNode obj: recurPRObjs) {
            var objExpr = obj.getNewExpr();
            prObjToCtxs.get(objExpr).forEach((k2, v) -> filteredPRObjToCtxs.put(objExpr, k2, v));
        }

        for (AllocNode obj: basePRObjs) {
            var objExpr = obj.getNewExpr();
            if (obj.getType() instanceof ArrayType) {
                prObjToCtxs.get(objExpr).forEach((k2, v) -> filteredPRObjToCtxs.put(objExpr, k2, v));
                continue;
            }


            Set<AllocNode> ctxObjsOnLayer1 = Sets.newSet();
            TwoKeyMultiMap<SparkField, AllocNode, AllocNode> precisionIrrLayer1CtxToParamPts = Maps.newTwoKeyMultiMap();
            for (int idx = 0; idx < maxMatchLayer; idx++) {
                MultiMap<AllocNode, STraversalResult> traversalResultPerCheckLayer = filteredTravResults.get(idx);
                int checkLayer = 1;
                for (STraversalResult travResult : traversalResultPerCheckLayer.get(obj)) {
                    List<List<MultiMap<LocalVarNode, Node>>> matchedLayerOfPassingArgsOfNonStatic = travResult.getMatchedLayerOfPassingArgsOfNonStatic();
                    List<List<MultiMap<LocalVarNode, Node>>> matchedLayerOfPassingArgsOfStatic = travResult.getMatchedLayerOfPassingArgsOfStatic();
                    SparkField field = travResult.getField();
                    ctxObjsOnLayer1.addAll(travResult.ctxObjsOnLayerOf(checkLayer));
                    var nonStaticArgList = matchedLayerOfPassingArgsOfNonStatic.get(checkLayer);
                    var staticArgList = matchedLayerOfPassingArgsOfStatic.get(checkLayer);
                    boolean excluded = true;
                    if((nonStaticArgList == null || nonStaticArgList.isEmpty()) && (staticArgList == null || staticArgList.isEmpty())){
                        excluded = travResult.getMatchedCtxObjsOfThis(checkLayer).isEmpty();
                    }else if(staticArgList != null && !staticArgList.isEmpty()) {
                        excluded = false;
                    }else{
                        var passingArgsOfAllMtds = nonStaticArgList.stream().filter(l -> l != null && !l.isEmpty()).map(MultiMap::values).flatMap(Collection::stream).toList();

                        Set<AllocNode> inPTSofAllArgs = passingArgsOfAllMtds.stream().map(ptrSetCache::ptsOf).flatMap(Set::stream).collect(Collectors.toSet());
                        Set<AllocNode> basePRObjsInInPts = Sets.newSet(inPTSofAllArgs);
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
                            var layer1ctxObjs = travResult.ctxObjsOnLayerOf(checkLayer); // checkLayer always will be 1 here
                            for (MultiMap<LocalVarNode, Node> paramToArgs : nonStaticArgList) {
                                for (LocalVarNode param : paramToArgs.keySet()) {
                                    for (Node arg : paramToArgs.get(param)) {
                                        if(arg instanceof LocalVarNode localArgVar){
                                            Set<Value> recvVars = methodCallDetail.getRecvValueOfArgAndParam(localArgVar, param);
                                            for (Value recvVar : recvVars) {
                                                LocalVarNode recvVarNode = pag.findLocalVarNode(recvVar);
                                                var recvObjsAsCtx = ptrSetCache.ptsOf(recvVarNode).stream().filter(layer1ctxObjs::contains).collect(Collectors.toSet());
                                                if(helper.checkIfThis(recvVarNode)) {
                                                }else{
                                                    recvObjsAsCtx.forEach(
                                                            recvObj -> {
                                                                ptrSetCache.ptsOf(localArgVar).forEach(o -> precisionIrrLayer1CtxToParamPts.put(field, recvObj, o));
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
            Set<AllocNode> toBeRemovedCtxOverAllF = Sets.newSet();
            if(!precisionIrrLayer1CtxToParamPts.isEmpty()){
                List<Set<AllocNode>> toBeRmvCtxPerF = new ArrayList<>();
                for (SparkField field : precisionIrrLayer1CtxToParamPts.keySet()) {
                    MultiMap<AllocNode, AllocNode> ctxObjToParamPtsPerF = precisionIrrLayer1CtxToParamPts.get(field);

                    int totalPts = 0;
                    Set<AllocNode> largestPtsPartition = Set.of();
                    for (Set<AllocNode> partition : getPartitions(ctxObjToParamPtsPerF).values()) {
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
                    for (Set<AllocNode> partitionPerF : toBeRmvCtxPerF.stream().sorted(Comparator.comparingInt(Set::size)).toList()) {
                        if(toBeRemovedCtxOverAllF.isEmpty()){
                            toBeRemovedCtxOverAllF.addAll(partitionPerF);
                        }else{
                            toBeRemovedCtxOverAllF.retainAll(partitionPerF);
                        }
                    }
                }
            }

            toBeRemovedCtxOverAllF.forEach(ctxObj -> objToRemovedCtx.put(objExpr, ctxObj.getNewExpr()));
            for (AllocNode ctxObj : ctxObjsOnLayer1) {
                if(!toBeRemovedCtxOverAllF.contains(ctxObj)){
                    filteredPRObjToCtxs.put(objExpr, ctxObj.getNewExpr(), placeCtxObj);
                }
            }
        }
        addCtxForBasePRObjs(filteredTravResults, basePRObjs, recurPRObjs, filteredPRObjToCtxs);
        return filteredPRObjToCtxs;
    }



    private <T> Map<T, Set<T>> getPartitions(MultiMap<T, T> map) {
        MultiMap<T, T> invertedMap = Maps.newMultiMap();
        map.forEach((k, v) -> invertedMap.put(v, k));

        TwoKeyMap<T, T, Integer> overlap = Maps.newTwoKeyMap();
        invertedMap.forEachSet((v, keys) -> {
            List<T> keyList = keys.stream().toList();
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
        });


        UnionFind<T> uf = new UnionFind<>();
        overlap.forEach((k1, k2, v) -> {
            var s1 = map.get(k1);
            var s2 = map.get(k2);
            var smallSize = Math.min(s1.size(), s2.size());
            var largeSize = Math.max(s1.size(), s2.size());
            double threshold = largeSize > 100 ? 0.5 : 0.9;
            if ((double) smallSize / (double) largeSize >= threshold && v >= Math.min(largeSize * threshold, 100)) {
                uf.union(k1, k2);
            }
        });

        return uf.getDisjointSets();

    }


    private void addCtxForBasePRObjs(List<MultiMap<AllocNode, STraversalResult>> traversalResults, Set<AllocNode> basePRObjs,
                                     Set<AllocNode> recurPRObjs,
                                     TwoKeyMultiMap<Object, Object, Object> prObjToCtxs) {

        var oag = moonData.oag();
        var mcd = MethodCallDetail.v();
        int size;
        do {
            size = prObjToCtxs.size();
            Set<AllocNode> prObjs = Sets.newSet(basePRObjs);
            prObjs.addAll(recurPRObjs);
            for (AllocNode prObj : prObjs) {
                for (MultiMap<AllocNode, STraversalResult> traversalResult : traversalResults) {
                    for (STraversalResult sTraversalResult : traversalResult.get(prObj)) {
                        sTraversalResult.getAllNewlyAllocObjs().stream()
                                .filter(o -> {

                                    if(!prObjs.contains(o)) return false;
                                    if(!Sets.haveOverlap(oag.getPredsOf(prObj), oag.getPredsOf(o))) return false;

                                    if(o.getMethod().isStatic()){
                                        return mcd.connectedStaticMtds(o.getMethod(), prObj.getMethod());
                                    }
                                    return true;

                                })
                                .forEach(
                                        o -> {
                                            prObjToCtxs.get(o.getNewExpr()).forEach((k2, v) -> prObjToCtxs.put(prObj.getNewExpr(), k2, v));
                                        }
                                );
                    }
                }
            }
        }while (prObjToCtxs.size() != size);
    }

}
