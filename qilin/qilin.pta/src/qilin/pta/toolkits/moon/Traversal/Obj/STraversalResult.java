package qilin.pta.toolkits.moon.Traversal.Obj;

import pascal.taie.collection.Maps;
import pascal.taie.collection.MultiMap;
import pascal.taie.collection.Sets;
import qilin.core.pag.AllocNode;
import qilin.core.pag.LocalVarNode;
import qilin.core.pag.Node;
import soot.SootMethod;
import soot.jimple.spark.pag.SparkField;

import java.util.*;
import java.util.stream.Collectors;

public class STraversalResult {
    private final List<Set<AllocNode>> matchedCtxObjsOfThisAsParam;
    private final List<Set<AllocNode>> matchedCtxObjsOfParamNonStatic;
    private final List<List<MultiMap<LocalVarNode, Node>>> matchedLayerOfPassingArgsOfStatic;
    private final List<List<MultiMap<LocalVarNode, Node>>> matchedLayerOfPassingArgsOfNonStatic;
    private final List<Set<AllocNode>> newlyAllocObjs;
    private final int recordSize;
    private boolean metParamOfAllocatedMethod;
    private final Set<SootMethod> visitedMethods = new HashSet<>();
    private final SparkField field;
    private final LocalVarNode varStored;

    public STraversalResult(int matchLayer, SparkField field, LocalVarNode varStored) {
        this.varStored = varStored;
        this.field = field;
        matchLayer ++;
        recordSize = matchLayer;
        matchedCtxObjsOfThisAsParam = new ArrayList<>(matchLayer);
        matchedCtxObjsOfParamNonStatic = new ArrayList<>(matchLayer);
        newlyAllocObjs = new ArrayList<>(matchLayer);
        matchedLayerOfPassingArgsOfNonStatic = new ArrayList<>(matchLayer);
        matchedLayerOfPassingArgsOfStatic = new ArrayList<>(matchLayer);
        for (int i = 0; i < matchLayer; i++) {
            matchedCtxObjsOfThisAsParam.add(null);
            matchedCtxObjsOfParamNonStatic.add(null);
            newlyAllocObjs.add(null);
            matchedLayerOfPassingArgsOfNonStatic.add(null);
            matchedLayerOfPassingArgsOfStatic.add(null);
        }
    }

    public SparkField getField() {
        return field;
    }

    public Set<SootMethod> getVisitedMethods(){
        return visitedMethods;
    }
    public void addVisitedMethod(SootMethod method) {
        visitedMethods.add(method);
    }

    public void hasMetParamOfAllocatedMethod() {
        this.metParamOfAllocatedMethod = true;
    }
    public boolean isMetParamOfAllocatedMethod() {
        return metParamOfAllocatedMethod;
    }

    public int getRecordSize() {
        return recordSize;
    }



    public void addNewlyAllocObj(AllocNode newlyAllocObj, int index) {
        if(this.newlyAllocObjs.get(index) == null){
            Set<AllocNode> newlyAllocObjs = Sets.newSet();
            newlyAllocObjs.add(newlyAllocObj);
            this.newlyAllocObjs.set(index, newlyAllocObjs);
        }else{
            this.newlyAllocObjs.get(index).add(newlyAllocObj);
        }
    }

    public void addMatchedCtxObjsByThisAsParam(Set<AllocNode> matchedCtxObjsOfThis, int index) {
        if(matchedCtxObjsOfThis.isEmpty()) return;
        if(this.matchedCtxObjsOfThisAsParam.get(index) == null){
            this.matchedCtxObjsOfThisAsParam.set(index, Sets.newSet(matchedCtxObjsOfThis));
        }else{
            this.matchedCtxObjsOfThisAsParam.get(index).addAll(matchedCtxObjsOfThis);
        }
    }

    public void addMatchedCtxObjsOfParam(Set<AllocNode> matchedCtxObjsOfParam, int index, LocalVarNode parameter, Set<Node> passingArgs, boolean isInStatic) { // , Set<Node> passingArgs
        if(matchedCtxObjsOfParam.isEmpty()) return;


        if(this.matchedCtxObjsOfParamNonStatic.get(index) == null){
            this.matchedCtxObjsOfParamNonStatic.set(index, Sets.newSet(matchedCtxObjsOfParam));
        }else{
            this.matchedCtxObjsOfParamNonStatic.get(index).addAll(matchedCtxObjsOfParam);
        }



        if(!passingArgs.isEmpty()){

            List<List<MultiMap<LocalVarNode, Node>>> targetLayerOfPassingArgs = isInStatic ? matchedLayerOfPassingArgsOfStatic : matchedLayerOfPassingArgsOfNonStatic;
            if(targetLayerOfPassingArgs.get(index) == null){
                targetLayerOfPassingArgs.set(index, new ArrayList<>());
            }
            MultiMap<LocalVarNode, Node> multiMap = Maps.newMultiMap();
            multiMap.putAll(parameter, passingArgs);
            targetLayerOfPassingArgs.get(index).add(multiMap);
        }

    }



    public List<List<MultiMap<LocalVarNode, Node>>> getMatchedLayerOfPassingArgsOfNonStatic() {
        return matchedLayerOfPassingArgsOfNonStatic;
    }
    public List<List<MultiMap<LocalVarNode, Node>>> getMatchedLayerOfPassingArgsOfStatic() {
        return matchedLayerOfPassingArgsOfStatic;
    }

    public Set<AllocNode> getMatchedCtxObjsOfThis(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<AllocNode> matchedCtxObjsOfThis = this.matchedCtxObjsOfThisAsParam.get(index);
        return matchedCtxObjsOfThis == null ? Collections.emptySet() : Set.copyOf(matchedCtxObjsOfThis);
    }
    public Set<AllocNode> getMatchedCtxObjsOfParam(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<AllocNode> matchedCtxObjsOfParam = this.matchedCtxObjsOfParamNonStatic.get(index);
        return matchedCtxObjsOfParam == null ? Collections.emptySet() : Set.copyOf(matchedCtxObjsOfParam);
    }
    public Set<AllocNode> getNewlyAllocObjs(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<AllocNode> newlyAllocObjs = this.newlyAllocObjs.get(index);
        return newlyAllocObjs == null ? Collections.emptySet() : Set.copyOf(newlyAllocObjs);
    }


    public boolean hasSpecificCtxObj(AllocNode ctxObj){
        return this.matchedCtxObjsOfParamNonStatic.stream().anyMatch(s -> s != null && s.contains(ctxObj)) || this.matchedCtxObjsOfThisAsParam.stream().anyMatch(s -> s != null && s.contains(ctxObj));
    }

    public boolean hasSpecificNewlyAllocObj(AllocNode newlyAllocObj){
        return this.newlyAllocObjs.stream().anyMatch(s -> s != null && s.contains(newlyAllocObj));
    }

    public boolean hasAnyOfNewlyAllocObjs(Set<AllocNode> newlyAllocObjs){
        return this.newlyAllocObjs.stream().anyMatch(s -> s != null && !Collections.disjoint(s, newlyAllocObjs));
    }

    public boolean hasAnyOfCtxObjsOfThis(){
        return this.matchedCtxObjsOfThisAsParam.stream().anyMatch(s -> s != null && !s.isEmpty());
    }

    public Set<AllocNode> getAllNewlyAllocObjs(){
        Set<AllocNode> allNewlyAllocObjs = Sets.newSet();
        this.newlyAllocObjs.stream().filter(s -> s != null).forEach(allNewlyAllocObjs::addAll);
        return allNewlyAllocObjs;
    }

    public Set<AllocNode> ctxObjsOnLayerOf(int checkLayer){
        Set<AllocNode> ctxObjs = Sets.newSet();
        ctxObjs.addAll(getMatchedCtxObjsOfParam(checkLayer));
        ctxObjs.addAll(getMatchedCtxObjsOfThis(checkLayer));
        return ctxObjs;
    }

    public boolean hasNewlyAllocObjs(){
        return newlyAllocObjs.stream().anyMatch(allocNodes -> allocNodes != null && !allocNodes.isEmpty());
    }

}
