package qilin.pta.toolkits.moon.ObjFilters;

import qilin.core.pag.AllocNode;

import java.util.Set;

public interface Filter {
    default boolean filterBeforeMatch(AllocNode obj){
        return true;
    }
    default boolean modifyAfterMatch(Set<AllocNode> matchedObjs){
        return false;
    }

}
