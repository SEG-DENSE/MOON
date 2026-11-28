package qilin.pta.toolkits.moon.Traversal.Obj;

import pascal.taie.collection.Maps;
import pascal.taie.collection.MultiMap;
import qilin.core.pag.AllocNode;
import qilin.core.pag.ConstantNode;
import qilin.core.pag.ContextAllocNode;
import qilin.core.pag.LocalVarNode;
import qilin.pta.toolkits.moon.ObjFilters.ObjFilter;
import qilin.pta.toolkits.moon.Support.FieldRecorder;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import qilin.pta.toolkits.moon.Support.PtrSetCache;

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
    public MultiMap<AllocNode, LocalVarNode> initializeObjToVarMap() {
        Set<LocalVarNode> containerVars = moonData.vfgForField().getContainerVars();
        Set<AllocNode> containerObjs = moonData.containers();
        MultiMap<AllocNode, LocalVarNode> containerObjToBaseVar = Maps.newConcurrentMultiMap();
        PtrSetCache ptrSetCache = moonData.ptrSetCache();
        FieldRecorder fieldRecorder = moonData.fieldRecorder();
        ObjFilter objFilter = new ObjFilter(this.objCtxLen, moonData.oag());

        Set<AllocNode> filteredContainerObjs = containerVars.parallelStream().map(ptrSetCache::ptsOf).flatMap(Collection::stream)
                .filter(o -> {
                    if (!containerObjs.contains(o)) return false;
                    if (!objFilter.filterBeforeMatch(o)) return false;
                    if (o instanceof ContextAllocNode) throw new RuntimeException("ContextAllocNode detected!");
                    return !(o instanceof ConstantNode) && o.getMethod() != null;
                }).collect(Collectors.toSet());

        containerVars.parallelStream().forEach(var -> {
            Set<AllocNode> pts = ptrSetCache.ptsOf(var);
            for (AllocNode obj : pts) {
                if (filteredContainerObjs.contains(obj)) {
                    containerObjToBaseVar.put(obj, var);
                }
            }
        });

        return containerObjToBaseVar;
    }
}
