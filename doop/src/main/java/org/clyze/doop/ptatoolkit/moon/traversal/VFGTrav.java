package org.clyze.doop.ptatoolkit.moon.traversal;

import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopNullType;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopPrimitiveType;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.moon.support.FieldFlowRecorder;
import org.clyze.doop.ptatoolkit.moon.support.FieldRecorder;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.support.Timer;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Type;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class VFGTrav {
    private static final Logger logger = LoggerFactory.getLogger(VFGTrav.class);
    private final int objCtxLen;
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final TravHelper helper;
    private final DoopPointsToAnalysisForMoon pta;
    public VFGTrav(int objCtxLen, MoonDataConstructor.MoonDataStructure moonData) {
        this.objCtxLen = objCtxLen;
        this.moonData = moonData;
        this.pta = moonData.pta();
        this.helper = new TravHelper(moonData, objCtxLen, pta);
    }



    public List<MultiMap<Obj, STraversalResult>> traverse(MultiMap<Obj, VFGVarNode> objToBaseVar){
        return Timer.runAndCount(() -> doTraversalForObj(objToBaseVar), "#VFG Traversal for Object Selection");
    }




    private List<MultiMap<Obj, STraversalResult>> doTraversalForObj(MultiMap<Obj, VFGVarNode> objToBaseVar){
        List<MultiMap<Obj, STraversalResult>> objToMatchRets = new ArrayList<>(objCtxLen);
        for (int i = 0; i < objCtxLen; i++) {
            objToMatchRets.add(new ConcurrentMultiMap<>());
        }


        logger.info("Number of container objects after filtering: {}", objToBaseVar.keySet().size());
        FieldRecorder fieldRecorder = moonData.fieldRecorder();
        FieldFlowRecorder fieldFlowRecorder = moonData.fieldFlowRecorder();
        DirectedGraph<Obj> oag = moonData.oag();

        StoredVarTraverser storedVarTraverser = new StoredVarTraverser(moonData, objCtxLen, helper);
        objToBaseVar.keySet().parallelStream().forEach(obj -> {

            objToBaseVar.get(obj).forEach(baseVar -> {
                if(helper.notInAllocatorMethod(obj, baseVar) || pta.methodOf(baseVar.getVar()).isStatic()) return;

                MultiMap<Field, VFGVarNode> fieldAndStoredFromVars = fieldRecorder.getFieldAndStoredFromVars(baseVar);
                for (Field storedField : fieldAndStoredFromVars.keySet()) {
                    for (VFGVarNode storedVar : fieldAndStoredFromVars.get(storedField)) {
                        if(pta.typeOf(storedVar.getVar()) instanceof DoopNullType || isIgnoredField(obj, storedField) ||
                                !fieldFlowRecorder.isConnceredField(obj, storedField))
                            continue;
                        // perform VFG traversal from storedVar
                        int toBeCheckedLen = determineToBeCheckedLen(obj, oag);
                        STraversalResult STraversalResult = storedVarTraverser.findSourceOfVarStoredIn(obj, storedVar, objCtxLen, storedField);
                        objToMatchRets.get(toBeCheckedLen - 1).put(obj, STraversalResult);
                    }
                }
                });
            });
        return objToMatchRets;
    }

    private int determineToBeCheckedLen(Obj obj, DirectedGraph<Obj> oag){
        int toBeCheckedLen;
        if(this.objCtxLen == 1){
            toBeCheckedLen = 1;
        }else if (this.objCtxLen == 2){
            if(!(obj.getType() instanceof DoopArrayType) && oag.predsOf(obj).size() == 1)
                toBeCheckedLen = 2;
            else
                toBeCheckedLen = 1;
        }else{
            throw new RuntimeException("Unsupported objCtxLen: " + this.objCtxLen);
        }
        return toBeCheckedLen;
    }



    private boolean isIgnoredField(Obj obj, Field field){
        boolean isRefType;

        if(obj.getType() instanceof DoopArrayType) {
            DoopArrayType arrayType = (DoopArrayType) obj.getType();
            isRefType = TypeSystem.isClassOrInterfaceType(arrayType.getElementType());
        }else{
            Type type = ((DoopRichField) field).getType();
            isRefType = TypeSystem.isConcernedType(type);
        }
        return !isRefType;
    }
    
}
