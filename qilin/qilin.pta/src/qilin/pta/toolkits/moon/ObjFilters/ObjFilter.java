package qilin.pta.toolkits.moon.ObjFilters;


import qilin.core.pag.AllocNode;
import qilin.pta.toolkits.common.OAG;
import qilin.pta.toolkits.moon.ObjFilters.FiltersBeforeMatch.MultiCtxFilter;

import java.util.Set;
import java.util.stream.Collectors;

public class ObjFilter {
    private final CompositeFilter filter = new CompositeFilter();

    private final int maxMatchLayer;
    private final OAG oag;
    private Set<AllocNode> filteredBeforeMatch;
    public ObjFilter(int maxMatchLayer, OAG oag){
        this.maxMatchLayer = maxMatchLayer;
        this.oag = oag;
        addFilterBeforeMatch();
//        addModifierAfterMatch();
    }


    private void addFilterBeforeMatch(){
        MultiCtxFilter multiCtxFilter = new MultiCtxFilter(maxMatchLayer, oag);
        filter.addBeforeFilter(multiCtxFilter);
    }

//    private void addModifierAfterMatch(){
//    }

    public Set<AllocNode> filterBeforeMatch(Set<AllocNode> objs){
        filteredBeforeMatch = objs.stream().filter(filter::filterBeforeMatch)
                .collect(Collectors.toSet());
        return filteredBeforeMatch;
    }

    public boolean filterBeforeMatch(AllocNode obj) {
        return filter.filterBeforeMatch(obj);
    }
}

