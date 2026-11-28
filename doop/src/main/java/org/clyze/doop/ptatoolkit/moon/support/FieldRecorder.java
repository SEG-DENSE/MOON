package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.clyze.doop.util.collection.twokeymultimap.ConcurrentTwoKeyMultiMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiMap;

import java.util.Set;
import java.util.stream.Collectors;

public class FieldRecorder {

    private final Field arrayIndex;
    public FieldRecorder(Field arrayIndex){
        this.arrayIndex = arrayIndex;
    }
    private final TwoKeyMultiMap<VFGVarNode, Field, VFGVarNode> varToFieldToStoreFromVar = new ConcurrentTwoKeyMultiMap<>();
    private final TwoKeyMultiMap<VFGVarNode, Field, VFGVarNode> varToFieldToLoadedToVar = new ConcurrentTwoKeyMultiMap<>();

    protected final MultiMap<Obj, Field> objToFields = new ConcurrentMultiMap<>();
    protected final MultiMap<Type, Field> typeToFields = new ConcurrentMultiMap<>();

    protected final MultiMap<Field, Obj> fieldToBaseObjs = new ConcurrentMultiMap<>();



    public void putLoad(VFGVarNode var, Field field, VFGVarNode loadedToVar){
        varToFieldToLoadedToVar.put(var, field, loadedToVar);
    }

    public void putStore(VFGVarNode var, Field field, VFGVarNode storeFromVar){
        varToFieldToStoreFromVar.put(var, field, storeFromVar);
    }
    public boolean hasStore(VFGVarNode var, Obj obj){
        return hasUsage(varToFieldToStoreFromVar, var, obj);
    }

    public boolean hasLoad(VFGVarNode var, Obj obj){
        return hasUsage(varToFieldToLoadedToVar, var, obj);
    }

    private boolean hasUsage(TwoKeyMultiMap<VFGVarNode, Field, VFGVarNode> usageMap, VFGVarNode var, Obj obj){
        if(obj.getType() instanceof DoopArrayType){
            return usageMap.containsKey(var);
        }
        if(!usageMap.containsKey(var)) return false;
        Set<Field> usageFields = usageMap.get(var).keySet();
        return !usageFields.isEmpty();
    }


    public Set<VFGVarNode> getStoredFromVars(VFGVarNode var, Field field){

        return varToFieldToStoreFromVar.get(var, field);
    }

    public Set<VFGVarNode> arrGetStoredFromVars(VFGVarNode var){
        return getStoredFromVars(var, arrayIndex);
    }

    public Set<VFGVarNode> getLoadedToVars(VFGVarNode var, Field field){
        return varToFieldToLoadedToVar.get(var, field);
    }

    public Set<Field> getLoadedFields(VFGVarNode var){
        return varToFieldToLoadedToVar.get(var).keySet();
    }

    public Set<Field> getStoredFields(VFGVarNode var){
        return varToFieldToStoreFromVar.get(var).keySet();
    }

    public MultiMap<Field, VFGVarNode> getFieldAndStoredFromVars(VFGVarNode var){
        return varToFieldToStoreFromVar.get(var);
    }



    public Set<Field> allFields(KeyTypeCollector openTypeCollector){
        return objToFields.values().parallelStream().filter(f -> openTypeCollector.isConcernedType( ((DoopRichField)f).getType())).collect(Collectors.toSet());
    }

    public void recordObjToField(Obj obj, Field field){
        objToFields.put(obj, field);
        typeToFields.put(obj.getType(), field);
        fieldToBaseObjs.put(field, obj);
    }



}
