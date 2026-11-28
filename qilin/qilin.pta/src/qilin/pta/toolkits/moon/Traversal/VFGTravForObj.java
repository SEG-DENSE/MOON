package qilin.pta.toolkits.moon.Traversal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pascal.taie.collection.Maps;
import pascal.taie.collection.MultiMap;
import pascal.taie.util.Timer;
import qilin.core.pag.AllocNode;
import qilin.core.pag.LocalVarNode;
import qilin.pta.toolkits.common.OAG;
import qilin.pta.toolkits.moon.Support.FieldFlowRecorder;
import qilin.pta.toolkits.moon.Support.FieldRecorder;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import qilin.pta.toolkits.moon.Traversal.Obj.StoredVarTraverser;
import qilin.pta.toolkits.moon.Traversal.Obj.STraversalResult;
import soot.*;
import soot.jimple.spark.pag.SparkField;

import java.util.ArrayList;
import java.util.List;

public class VFGTravForObj {
    private static final Logger logger = LoggerFactory.getLogger(VFGTravForObj.class);
    private final int objCtxLen;
    private final MoonDataConstructor.MoonDataStructure moonData;
    private final TravHelper helper;
    public VFGTravForObj(int objCtxLen, MoonDataConstructor.MoonDataStructure moonData) {
        this.objCtxLen = objCtxLen;
        this.moonData = moonData;
        this.helper = new TravHelper(moonData, objCtxLen);
    }



    public List<MultiMap<AllocNode, STraversalResult>> traverse(MultiMap<AllocNode, LocalVarNode> objToBaseVar){
        return Timer.runAndCount(() -> doTraversalForObj(objToBaseVar), "#VFG Traversal for Object Selection");
    }




    private List<MultiMap<AllocNode, STraversalResult>> doTraversalForObj(MultiMap<AllocNode, LocalVarNode> objToBaseVar){
        List<MultiMap<AllocNode, STraversalResult>> objToMatchRets = new ArrayList<>(objCtxLen);
        for (int i = 0; i < objCtxLen; i++) {
            objToMatchRets.add(Maps.newConcurrentMultiMap());
        }


        logger.info("Number of container objects after filtering: {}", objToBaseVar.keySet().size());
        FieldRecorder fieldRecorder = moonData.fieldRecorder();
        FieldFlowRecorder fieldFlowRecorder = moonData.fieldFlowRecorder();
        OAG oag = moonData.oag();

        StoredVarTraverser storedVarTraverser = new StoredVarTraverser(moonData, objCtxLen, helper);
        objToBaseVar.keySet().parallelStream().forEach(obj -> {

            objToBaseVar.get(obj).forEach(baseVar -> {
                if(helper.notInAllocatorMethod(obj, baseVar) || baseVar.getMethod().isStatic()) return;
                fieldRecorder.getFieldAndStoredFromVars(baseVar).forEach(
                    (storedField, storedVar) -> {
                        if(storedVar.getType() instanceof NullType || isIgnoredField(obj, storedField) ||
                                !fieldFlowRecorder.isConnceredField(obj, storedField))
                            return;
                        // perform VFG traversal from storedVar
                        int toBeCheckedLen = determineToBeCheckedLen(obj, oag);
                        STraversalResult STraversalResult = storedVarTraverser.findSourceOfVarStoredIn(obj, storedVar, objCtxLen, storedField);
                        objToMatchRets.get(toBeCheckedLen - 1).put(obj, STraversalResult);
                    });
                });
            });
        return objToMatchRets;
    }

    private int determineToBeCheckedLen(AllocNode obj, OAG oag){
        int toBeCheckedLen;
        if(this.objCtxLen == 1){
            toBeCheckedLen = 1;
        }else if (this.objCtxLen == 2){
            if(!(obj.getType() instanceof ArrayType) && oag.getPredsOf(obj).size() == 1)
                toBeCheckedLen = 2;
            else
                toBeCheckedLen = 1;
        }else{
            throw new RuntimeException("Unsupported objCtxLen: " + this.objCtxLen);
        }
        return toBeCheckedLen;
    }



    private boolean isIgnoredField(AllocNode obj, SparkField field){
        boolean isRefType;

        if(obj.getType() instanceof ArrayType arrayType) {
            isRefType = arrayType.baseType instanceof RefType;
        }else{
            Type type = field.getType();
            if(type instanceof PrimType) isRefType = false;
            else if(type instanceof RefType) isRefType = true;
            else if(type instanceof ArrayType arrayType){
                isRefType = arrayType.baseType instanceof RefType;
            }else {
                throw new RuntimeException("Unexpected type: " + type);
            }
        }
        return !isRefType;
    }
}
