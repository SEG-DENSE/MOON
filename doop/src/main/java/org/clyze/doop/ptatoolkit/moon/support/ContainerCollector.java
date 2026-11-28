package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ContainerCollector {


    private final DoopPointsToAnalysisForMoon pta;
    private final FieldRecorder fieldRecorder;
    private final FieldFlowRecorder fieldReachabilityRecorder;
    private final KeyTypeCollector keyTypeCollector;
    protected final MultiMap<Obj, Field> containerToFields = new ConcurrentMultiMap<>();
    public ContainerCollector(DoopPointsToAnalysisForMoon pta, FieldRecorder fieldRecorder, FieldFlowRecorder fieldReachabilityRecorder, KeyTypeCollector keyTypeCollector){
        this.pta = pta;
        this.fieldRecorder = fieldRecorder;
        this.fieldReachabilityRecorder = fieldReachabilityRecorder;
        this.keyTypeCollector = keyTypeCollector;
    }


    public void collect() {
        Set<Obj> toBeDetermined = ConcurrentHashMap.newKeySet();
        pta.allObjects().parallelStream().forEach(
                heap -> {
                    Type type = heap.getType();
                    if(type instanceof DoopArrayType){
                        containerToFields.put(heap, pta.getArrayIndex());
                    }else if(TypeSystem.isClassOrInterfaceType(type)){
                        if(keyTypeCollector.isConcernedType(type) && pta.methodOf(heap) != null){
                            toBeDetermined.add(heap);
                        }
                    }
                });

        toBeDetermined
                .parallelStream()
                .forEach(heap -> {
                    Set<Field> fields = fieldRecorder.objToFields.get(heap);
                    for (Field field : fields) {
                        DoopRichField richField = (DoopRichField) field;
                        if(!keyTypeCollector.isConcernedType(richField.getType())) continue;
                        if(fieldReachabilityRecorder.isConnceredField(heap, field)){
                            containerToFields.put(heap, field);
                        }
                    }
                });
    }


}
