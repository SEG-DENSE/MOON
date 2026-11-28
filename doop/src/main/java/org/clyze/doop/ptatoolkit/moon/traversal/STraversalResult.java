package org.clyze.doop.ptatoolkit.moon.traversal;



import org.clyze.doop.ptatoolkit.moon.Util;
import org.clyze.doop.ptatoolkit.moon.graph.VFGNode;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.*;
import java.util.stream.Collectors;

public class STraversalResult {
    private final List<Set<Obj>> matchedCtxObjsOfThisAsParam;
    private final List<Set<Obj>> matchedCtxObjsOfParamNonStatic;
    private final List<List<MultiMap<VFGVarNode, VFGNode>>> matchedLayerOfPassingArgsOfStatic;
    private final List<List<MultiMap<VFGVarNode, VFGNode>>> matchedLayerOfPassingArgsOfNonStatic;
    private final List<Set<Obj>> newlyAllocObjs;
    private final int recordSize;
    private boolean metParamOfAllocatedMethod;
    private final Set<Method> visitedMethods = new HashSet<>();
    private final Field field;
    private final VFGVarNode varStored;

    public STraversalResult(int matchLayer, Field field, VFGVarNode varStored) {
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

    public Field getField() {
        return field;
    }

    public Set<Method> getVisitedMethods(){
        return visitedMethods;
    }
    public void addVisitedMethod(Method method) {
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



    public void addNewlyAllocObj(Obj newlyAllocObj, int index) {
        if(this.newlyAllocObjs.get(index) == null){
            Set<Obj> newlyAllocObjs = new HashSet<>();
            newlyAllocObjs.add(newlyAllocObj);
            this.newlyAllocObjs.set(index, newlyAllocObjs);
        }else{
            this.newlyAllocObjs.get(index).add(newlyAllocObj);
        }
    }

    public void addMatchedCtxObjsByThisAsParam(Set<Obj> matchedCtxObjsOfThis, int index) {
        if(matchedCtxObjsOfThis.isEmpty()) return;
        if(this.matchedCtxObjsOfThisAsParam.get(index) == null){
            this.matchedCtxObjsOfThisAsParam.set(index, new HashSet<>(matchedCtxObjsOfThis));
        }else{
            this.matchedCtxObjsOfThisAsParam.get(index).addAll(matchedCtxObjsOfThis);
        }
    }

    public void addMatchedCtxObjsOfParam(Collection<Obj> matchedCtxObjsOfParam, int index, VFGVarNode parameter, Set<VFGNode> passingArgs, boolean isInStatic) { // , Set<Node> passingArgs
        if(matchedCtxObjsOfParam.isEmpty()) return;


        if(this.matchedCtxObjsOfParamNonStatic.get(index) == null){
            this.matchedCtxObjsOfParamNonStatic.set(index, new HashSet<>(matchedCtxObjsOfParam));
        }else{
            this.matchedCtxObjsOfParamNonStatic.get(index).addAll(matchedCtxObjsOfParam);
        }



        if(!passingArgs.isEmpty()){

            List<List<MultiMap<VFGVarNode, VFGNode>>> targetLayerOfPassingArgs = isInStatic ? matchedLayerOfPassingArgsOfStatic : matchedLayerOfPassingArgsOfNonStatic;
            if(targetLayerOfPassingArgs.get(index) == null){
                targetLayerOfPassingArgs.set(index, new ArrayList<>());
            }
            MultiMap<VFGVarNode, VFGNode> multiMap = new MultiHashMap<>();
            multiMap.putAll(parameter, passingArgs);
            targetLayerOfPassingArgs.get(index).add(multiMap);
        }

    }



    public List<List<MultiMap<VFGVarNode, VFGNode>>> getMatchedLayerOfPassingArgsOfNonStatic() {
        return matchedLayerOfPassingArgsOfNonStatic;
    }
    public List<List<MultiMap<VFGVarNode, VFGNode>>> getMatchedLayerOfPassingArgsOfStatic() {
        return matchedLayerOfPassingArgsOfStatic;
    }

    public Set<Obj> getMatchedCtxObjsOfThis(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<Obj> matchedCtxObjsOfThis = this.matchedCtxObjsOfThisAsParam.get(index);
        return matchedCtxObjsOfThis == null ? Collections.emptySet() : Collections.unmodifiableSet(matchedCtxObjsOfThis);
    }
    public Set<Obj> getMatchedCtxObjsOfParam(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<Obj> matchedCtxObjsOfParam = this.matchedCtxObjsOfParamNonStatic.get(index);
        return matchedCtxObjsOfParam == null ? Collections.emptySet() : Collections.unmodifiableSet(matchedCtxObjsOfParam);
    }
    public Set<Obj> getNewlyAllocObjs(int index) {
        if(index >= recordSize) return Collections.emptySet();
        Set<Obj> newlyAllocObjs = this.newlyAllocObjs.get(index);
        return newlyAllocObjs == null ? Collections.emptySet() : Collections.unmodifiableSet(newlyAllocObjs);
    }


    public boolean hasSpecificCtxObj(Obj ctxObj){
        return this.matchedCtxObjsOfParamNonStatic.stream().anyMatch(s -> s != null && s.contains(ctxObj)) || this.matchedCtxObjsOfThisAsParam.stream().anyMatch(s -> s != null && s.contains(ctxObj));
    }

    public boolean hasSpecificNewlyAllocObj(Obj newlyAllocObj){
        return this.newlyAllocObjs.stream().anyMatch(s -> s != null && s.contains(newlyAllocObj));
    }

    public boolean hasAnyOfNewlyAllocObjs(Set<Obj> newlyAllocObjs){
        return this.newlyAllocObjs.stream().anyMatch(s -> s != null && Util.haveOverlap(s, newlyAllocObjs));
    }

    public boolean hasAnyOfCtxObjsOfThis(){
        return this.matchedCtxObjsOfThisAsParam.stream().anyMatch(s -> s != null && !s.isEmpty());
    }

    public Set<Obj> getAllNewlyAllocObjs(){
        Set<Obj> allNewlyAllocObjs = new HashSet<>();
        this.newlyAllocObjs.stream().filter(s -> s != null).forEach(allNewlyAllocObjs::addAll);
        return allNewlyAllocObjs;
    }

    public Set<Obj> ctxObjsOnLayerOf(int checkLayer){
        Set<Obj> ctxObjs = new HashSet<>();
        ctxObjs.addAll(getMatchedCtxObjsOfParam(checkLayer));
        ctxObjs.addAll(getMatchedCtxObjsOfThis(checkLayer));
        return ctxObjs;
    }

    public boolean hasNewlyAllocObjs(){
        return newlyAllocObjs.stream().anyMatch(Objs -> Objs != null && !Objs.isEmpty());
    }

}
