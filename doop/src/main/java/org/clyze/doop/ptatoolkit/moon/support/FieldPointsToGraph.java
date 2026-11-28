package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.moon.graph.SimpleGraph;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.ptatoolkit.util.Triple;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiHashMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiMap;

import java.util.Iterator;
import java.util.Optional;
import java.util.Set;

public class FieldPointsToGraph {

    private final SimpleGraph<Obj> fieldPointsToGraph = new SimpleGraph<>();
    private final TwoKeyMultiMap<Obj, Obj, Field> objToPointedByToField = new TwoKeyMultiHashMap<>();
    private final TwoKeyMultiMap<Obj, Field, Obj> objFieldPointsTo = new TwoKeyMultiHashMap<>();

    private boolean valid = true;
    public FieldPointsToGraph(DoopPointsToAnalysisForMoon pta) {
        Timer.runAndCount(() -> init(pta), "BuildFPG");
    }

    private void init(DoopPointsToAnalysisForMoon pta) {
        Optional<Iterator<Triple<Obj, Field, Obj>>> opItr = pta.fieldPointsToIterator();
        if (opItr.isPresent()) {
            opItr.get().forEachRemaining(triple -> {
                Obj baseObj = triple.getFirst();
                DoopRichField field = (DoopRichField) triple.getSecond();
                Obj obj = triple.getThird();
                if(isIgnored(field.getType())) return;
                if (pta.methodOf(baseObj) == null) return;
                addFieldPointsToGraph(baseObj, field, obj);
            });
        } else {
            valid = false;
        }
    }

    public boolean isValid() {
        return valid;
    }

    public boolean validInstanceField(Obj baseObj, Field field){
        if (!valid) return true;
        return objFieldPointsTo.containsKey(baseObj, field);
    }

    public void addFieldPointsToGraph(Obj baseObj, Field field, Obj obj) {
        fieldPointsToGraph.addEdge(baseObj, obj);
        objToPointedByToField.put(baseObj, obj, field);
        objFieldPointsTo.put(baseObj, field, obj);

    }
    public boolean hasFieldPointsTo(Obj baseObj, Obj obj) {
        return fieldPointsToGraph.succsOf(baseObj).contains(obj);
    }

    public Set<Obj> getFieldPointsTo(Obj baseObj, Field field) {
        return objFieldPointsTo.get(baseObj, field);
    }
    public Set<Field> getAllFieldsOf(Obj baseObj){
        return objFieldPointsTo.get(baseObj).keySet();
    }

    public Set<Obj> getFieldPointsTo(Obj baseObj) {
        return fieldPointsToGraph.succsOf(baseObj);
    }

    public Set<Obj> getFieldPointsFrom(Obj obj) {
        return fieldPointsToGraph.predsOf(obj);
    }

    private boolean isIgnored(Type type){
        return !TypeSystem.isConcernedType(type);
    }



}
