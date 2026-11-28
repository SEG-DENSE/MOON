package org.clyze.doop.ptatoolkit.moon.objfiltering;

import org.clyze.doop.ptatoolkit.moon.doop.DoopCallGraph;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

public class ObjFilter {


    private final int maxMatchLayer;
    private final DirectedGraph<Obj> oag;
    private final DoopPointsToAnalysisForMoon pta;
    private final DoopCallGraph callGraph;

    public ObjFilter(MoonDataConstructor.MoonDataStructure moonData, int maxMatchLayer) {
        this.oag = moonData.oag();
        this.pta = moonData.pta();
        this.callGraph = pta.getCallGraph();
        this.maxMatchLayer = maxMatchLayer;
    }

    public boolean isFilteredOut(Obj obj) {

        Set<Obj> crtObjs = new HashSet<>();
        crtObjs.add(obj);
        for (int i = 0; i < this.maxMatchLayer; i++) {
            Set<Obj> preds = crtObjs.stream().map(oag::predsOf).flatMap(Collection::stream).collect(Collectors.toSet());
            int predSize = preds.size();
            if (hasEmptyCtx (crtObjs)) predSize ++;
            if(predSize > 1) return false;
            crtObjs = preds;
        }
        return true;
    }

    private boolean hasEmptyCtx(Set<Obj> objs) {

        return objs.stream().anyMatch(o -> {
            Method m = pta.methodOf(o);
            if (m == null || !m.isStatic()) return false;
            // recusrively find the callers of m, and if there is any that is cinit, return true;
            return callGraph.calledByCinit(m);
        });
    }
}
