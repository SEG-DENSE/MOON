package org.clyze.doop.ptatoolkit.moon.traversal;

import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.moon.objfiltering.ObjFilter;
import org.clyze.doop.ptatoolkit.moon.support.FieldRecorder;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

public class TraversalInitializer {

    private final MoonDataConstructor.MoonDataStructure moonData;
    private final int objCtxLen;

    public TraversalInitializer(MoonDataConstructor.MoonDataStructure moonData, int objCtxLen){
        this.moonData = moonData;
        this.objCtxLen = objCtxLen;
    }
    public MultiMap<Obj, VFGVarNode> initializeObjToVarMap() {
        Set<VFGVarNode> containerVars = moonData.vfgForField().getContainerVars();
        Set<Obj> containerObjs = moonData.containers();
        MultiMap<Obj, VFGVarNode> containerObjToBaseVar = new ConcurrentMultiMap<>();
        FieldRecorder fieldRecorder = moonData.fieldRecorder();
        ObjFilter objFilter = new ObjFilter(moonData, this.objCtxLen);

        DoopPointsToAnalysisForMoon pta = moonData.pta();
        Set<Obj> filteredContainerObjs = containerVars.parallelStream().map(n -> pta.pointsToSetOf(n.getVar())).flatMap(Collection::stream)
                .filter(o -> {
                    if (!containerObjs.contains(o)) return false;
                    if (objFilter.isFilteredOut(o)) return false;
                    return pta.methodOf(o) != null;
                }).collect(Collectors.toSet());

        containerVars.parallelStream().forEach(var -> {
            Set<Obj> pts = pta.pointsToSetOf(var.getVar());
            for (Obj obj : pts) {
                if (filteredContainerObjs.contains(obj)) {
                    containerObjToBaseVar.put(obj, var);
                }
            }
        });

        return containerObjToBaseVar;
    }
}
