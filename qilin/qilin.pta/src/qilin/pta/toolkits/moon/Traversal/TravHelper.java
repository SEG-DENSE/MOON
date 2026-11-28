package qilin.pta.toolkits.moon.Traversal;

import pascal.taie.collection.Maps;
import pascal.taie.collection.Sets;
import qilin.core.pag.AllocNode;
import qilin.core.pag.FlowKind;
import qilin.core.pag.LocalVarNode;
import qilin.core.pag.Node;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import soot.SootMethod;

import java.util.*;
import java.util.stream.Collectors;

public class TravHelper {
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final Map<AllocNode, Map<AllocNode, Integer>> ctxObjsCache = Maps.newConcurrentMap();
    private final int maxCtxLayer;
    public TravHelper(MoonDataConstructor.MoonDataStructure moonData, int maxCtxLayer){
        this.moonData = moonData;
        this.maxCtxLayer = maxCtxLayer;
    }



    public boolean notInAllocatorMethod(AllocNode obj, LocalVarNode var){
        SootMethod inMethod = var.getMethod();
        var objToInvokedMethods = moonData.objToIvkMtds();
        var oag = moonData.oag();
        if(!objToInvokedMethods.containsKey(obj) || objToInvokedMethods.get(obj).contains(inMethod)) return false;
        Set<AllocNode> allocators = oag.getPredsOf(obj);
        return allocators.stream().noneMatch(o -> objToInvokedMethods.containsKey(o) && objToInvokedMethods.get(o).contains(inMethod));
    }

    public Set<AllocNode> reachingPTS(Node node){
        return moonData.ptrSetCache().ptsOf(node);
    }

    public boolean checkIfThis(Node node) {
        if(node instanceof LocalVarNode lvn){
            LocalVarNode thisVar = (LocalVarNode) moonData.pag().getMethodPAG(lvn.getMethod()).nodeFactory().caseThis();
            boolean isThis = node.equals(thisVar);
            boolean isLocalAssignedFromThis = moonData.vfgForField().getPredsOf(node).stream().anyMatch(inEdge -> inEdge.source().equals(thisVar) && inEdge.flowKind().equals(FlowKind.LOCAL_ASSIGN));
            return isThis || isLocalAssignedFromThis;
        }
        return false;
    }

    public List<Set<AllocNode>> collectCtxObjCalledOn(Node crtPtr, AllocNode obj) {
        var objToIvkMtds = moonData.objToIvkMtds();
        Map<AllocNode, Integer> ctxs = getCtxObjsOf(obj);
        Set<AllocNode> ctxObjs = ctxs.keySet();
        SootMethod crtMethod = ((LocalVarNode) crtPtr).getMethod();
        List<Set<AllocNode>> result = new ArrayList<>(this.maxCtxLayer + 1);
        for (int i = 0; i < this.maxCtxLayer + 1; i ++){
            result.add(Collections.emptySet());
        }
        int maxLayer = -1;
        for (AllocNode ctxObj : ctxObjs) {
            if(objToIvkMtds.containsKey(ctxObj) && objToIvkMtds.get(ctxObj).contains(crtMethod)){
                int layer = ctxs.get(ctxObj);
                maxLayer = Math.max(layer,maxLayer);
                if (result.get(layer).isEmpty()) {
                    result.set(layer, Sets.newHybridSet());
                }
                result.get(layer).add(ctxObj);
            }
        }
        if(maxLayer == -1) return List.of();
        return result;
    }

    public Map<AllocNode, Integer> getCtxObjsOf(AllocNode obj) {
        var oag = moonData.oag();
        return ctxObjsCache.computeIfAbsent(obj, k -> {
            Map<AllocNode, Integer> result = Maps.newMap();
            List<Set<AllocNode>> layerOfCtxObjs = new ArrayList<>();
            layerOfCtxObjs.add(Sets.newSet(Set.of(obj))); // index 0 for current obj.
            layerOfCtxObjs.add(Sets.newSet(moonData.oag().getPredsOf(obj))); // index 1 for first allocators of current obj.

            for (int i = 2; i <= maxCtxLayer; i++) {
                layerOfCtxObjs.add(Sets.newSet(layerOfCtxObjs.get(i - 1).stream().map(oag::getPredsOf).flatMap(Set::stream).collect(Collectors.toSet())));
            }
            Set<AllocNode> alreadyIn = Sets.newSet();
            for (int i = 0; i < layerOfCtxObjs.size(); i++) {
                Set<AllocNode> layerCtx = layerOfCtxObjs.get(i);
                for (AllocNode ctx : layerCtx) {
                    if (alreadyIn.contains(ctx)) continue;
                    alreadyIn.add(ctx);
                    result.put(ctx, i);
                }
            }
            return result;
        });
    }
}
