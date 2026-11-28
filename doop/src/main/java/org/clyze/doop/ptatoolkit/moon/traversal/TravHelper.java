package org.clyze.doop.ptatoolkit.moon.traversal;



import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceMethod;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.moon.support.FieldPointsToGraph;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.support.VFGNodeFactory;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class TravHelper {
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final Map<Obj, Map<Obj, Integer>> ctxObjsCache = new ConcurrentHashMap<>();
    private final int maxCtxLayer;
    private final DoopPointsToAnalysisForMoon pta;
    private final VFGNodeFactory vfgNodeFactory;
    private final FieldPointsToGraph fpg;
    public TravHelper(MoonDataConstructor.MoonDataStructure moonData, int maxCtxLayer,
                      DoopPointsToAnalysisForMoon pta) {
        this.moonData = moonData;
        this.maxCtxLayer = maxCtxLayer;
        this.pta = pta;
        this.vfgNodeFactory = moonData.vfgNodeFactory();
        this.fpg = moonData.fieldPointsToGraph();
    }



    public boolean notInAllocatorMethod(Obj obj, VFGVarNode var){
        Method inMethod = pta.methodOf(var.getVar());
        MultiMap<Obj, Method> objToInvokedMethods = moonData.objToIvkMtds();
        DirectedGraph<Obj> oag = moonData.oag();
        if(!objToInvokedMethods.containsKey(obj) || objToInvokedMethods.get(obj).contains(inMethod)) return false;
        Collection<Obj> allocators = oag.predsOf(obj);
        return allocators.stream().noneMatch(o -> objToInvokedMethods.containsKey(o) && objToInvokedMethods.get(o).contains(inMethod));
    }

    public Set<Obj> reachingPTS(VFGNode node){
        if (node instanceof VFGVarNode) {
            VFGVarNode vfgVarNode = (VFGVarNode) node;
            return pta.pointsToSetOf(vfgVarNode.getVar());
        } else if (node instanceof VFGInstanceFieldNode) {
            VFGInstanceFieldNode instanceFieldNode = (VFGInstanceFieldNode) node;
            return fpg.getFieldPointsTo(instanceFieldNode.getBase(), instanceFieldNode.getField());
        } else if (node instanceof VFGStaticFieldNode) {
            VFGStaticFieldNode vfgStaticFieldNode = (VFGStaticFieldNode) node;
            return pta.pointsToSetOf(vfgStaticFieldNode.getField());
        } else if (node instanceof VFGObjNode) {
            throw new RuntimeException("should be reached.");
        } else {
            throw new RuntimeException("Unknown node type: " + node.getClass());
        }
    }

    public boolean checkIfThis(VFGNode node) {
        if(node instanceof VFGVarNode){
            VFGVarNode lvn = (VFGVarNode) node;
            Method inMethod = pta.methodOf(lvn.getVar());
            if (inMethod instanceof DoopInstanceMethod) {
                DoopInstanceMethod instanceMethod = (DoopInstanceMethod) inMethod;
                VFGVarNode thisVar = vfgNodeFactory.getVarNode(instanceMethod.getThis());
                Set<VFGVarNode> thisAliases = thisVar.getThisAliases();
                if (thisAliases.isEmpty() || !thisAliases.contains(thisVar)) {
                    throw new RuntimeException("This var should have itself as its this alias.");
                }
                return thisAliases.contains(lvn);
            }

        }
        return false;
    }

    public List<Set<Obj>> collectCtxObjCalledOn(VFGNode crtPtr, Obj obj) {
        MultiMap<Obj, Method> objToIvkMtds = moonData.objToIvkMtds();
        Map<Obj, Integer> ctxs = getCtxObjsOf(obj);
        Set<Obj> ctxObjs = ctxs.keySet();
        Method crtMethod = pta.methodOf(((VFGVarNode) crtPtr).getVar());
        List<Set<Obj>> result = new ArrayList<>(this.maxCtxLayer + 1);
        for (int i = 0; i < this.maxCtxLayer + 1; i ++){
            result.add(Collections.emptySet());
        }
        int maxLayer = -1;
        for (Obj ctxObj : ctxObjs) {
            if(objToIvkMtds.containsKey(ctxObj) && objToIvkMtds.get(ctxObj).contains(crtMethod)){
                int layer = ctxs.get(ctxObj);
                maxLayer = Math.max(layer,maxLayer);
                if (result.get(layer).isEmpty()) {
                    result.set(layer, new HashSet<>());
                }
                result.get(layer).add(ctxObj);
            }
        }
        if(maxLayer == -1) return Collections.emptyList();
        return result;
    }

    public Map<Obj, Integer> getCtxObjsOf(Obj obj) {
        DirectedGraph<Obj> oag = moonData.oag();
        return ctxObjsCache.computeIfAbsent(obj, k -> {
            Map<Obj, Integer> result = new HashMap<>();
            List<Set<Obj>> layerOfCtxObjs = new ArrayList<>();
            layerOfCtxObjs.add(Collections.singleton(obj)); // index 0 for current obj.
            layerOfCtxObjs.add(new HashSet<>(moonData.oag().predsOf(obj))); // index 1 for first allocators of current obj.

            for (int i = 2; i <= maxCtxLayer; i++) {
                layerOfCtxObjs.add(new HashSet<>(layerOfCtxObjs.get(i - 1).stream().map(oag::predsOf).flatMap(Collection::stream).collect(Collectors.toSet())));
            }
            Set<Obj> alreadyIn = new HashSet<>();
            for (int i = 0; i < layerOfCtxObjs.size(); i++) {
                Set<Obj> layerCtx = layerOfCtxObjs.get(i);
                for (Obj ctx : layerCtx) {
                    if (alreadyIn.contains(ctx)) continue;
                    alreadyIn.add(ctx);
                    result.put(ctx, i);
                }
            }
            return result;
        });
    }
}
