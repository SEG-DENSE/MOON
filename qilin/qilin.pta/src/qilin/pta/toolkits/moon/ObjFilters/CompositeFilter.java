package qilin.pta.toolkits.moon.ObjFilters;

import qilin.core.pag.AllocNode;

import java.util.ArrayList;
import java.util.List;

public class CompositeFilter implements Filter {
    private final List<Filter> beforeFilters = new ArrayList<>();
    private final List<Filter> afterFilters = new ArrayList<>();
    public void addBeforeFilter(Filter filter){
        beforeFilters.add(filter);
    }

    public void addAfterModifier(Filter filter){
        afterFilters.add(filter);
    }


    @Override
    public boolean filterBeforeMatch(AllocNode obj) {
        return beforeFilters.stream().allMatch(filter -> filter.filterBeforeMatch(obj));
    }
}
