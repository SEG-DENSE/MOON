package qilin.core.builder;


import pascal.taie.collection.*;
import qilin.core.pag.*;
import soot.*;
import soot.jimple.InstanceInvokeExpr;
import soot.jimple.InvokeExpr;

import java.util.*;
import java.util.stream.Collectors;

public class MethodCallDetail {
    public static final Object STATIC_OBJ_CTX = new Object();
    private final TwoKeyMultiMap<SootMethod, Object, SootMethod> calleeToCtxAndCaller = Maps.newTwoKeyMultiMap();
    private final TwoKeyMultiMap<SootMethod, SootMethod, Object> callerCalleeToRecvObj = Maps.newTwoKeyMultiMap();

    private final MultiMap<SootMethod, SootMethod> callerToCallee = Maps.newConcurrentMultiMap();
    private final MultiMap<SootMethod, SootMethod> calleeToCaller = Maps.newConcurrentMultiMap();

    private final MultiMap<LocalVarNode, InstanceInvokeExpr> recvToInvokeExprs = Maps.newConcurrentMultiMap();


    private final TwoKeyMultiMap<LocalVarNode, LocalVarNode, Value> argToParamToRecvValue = Maps.newConcurrentTwoKeyMultiMap();

    private static final MethodCallDetail instance = new MethodCallDetail();
    public static MethodCallDetail v() {
        return instance;
    }



    private boolean enabled = false;
    private boolean initialized = false;
    public void enable() {
        enabled = true;
        initialized = true;
    }
    public void disable(){
        enabled = false;
    }
    private MethodCallDetail() {
    }


    public TwoKeyMultiMap<SootMethod, Object, SootMethod> getCalleeToCtxAndCaller() {
        return calleeToCtxAndCaller;
    }

    public void addCalleeToCtxAndCaller(SootMethod callee, Object ctx, SootMethod caller) {
        if(!enabled) return;
        callerToCallee.put(caller, callee);
        calleeToCaller.put(callee, caller);
        if(ctx instanceof AllocNode || ctx.equals(STATIC_OBJ_CTX)) {
            if(ctx instanceof ContextAllocNode){
                ctx = ((ContextAllocNode) ctx).base();
            }
            calleeToCtxAndCaller.put(callee, ctx, caller);

            callerCalleeToRecvObj.put(caller, callee, ctx);
        }
        else
            throw new RuntimeException("Unknown context type");
    }

    private void checkInitialized(){
        if(!initialized) throw new RuntimeException("MethodCallDetail is not initialized");
    }
    public MultiMap<Object, SootMethod> usageCtxAndCallerOf(SootMethod callee) {
        checkInitialized();
        return calleeToCtxAndCaller.get(callee);
    }

    public Set<SootMethod> getCallersOf(SootMethod callee){
        checkInitialized();
        return calleeToCaller.get(callee);
    }

    public Set<SootMethod> getCalleesOf(SootMethod caller){
        checkInitialized();
        return callerToCallee.get(caller);
    }




    public void addInvokeExpr(LocalVarNode receiver, InstanceInvokeExpr invokeExpr){
        recvToInvokeExprs.put(receiver, invokeExpr);
    }


    public boolean isReceiver(LocalVarNode node){
        checkInitialized();
        return recvToInvokeExprs.containsKey(node);
    }
    public boolean isReceiver(LocalVarNode node, AllocNode obj){
        checkInitialized();
//        return recvToInvokeExprs.containsKey(node);
        if(!recvToInvokeExprs.containsKey(node)) return false;
        if(obj.getType() instanceof ArrayType) return false;
        Set<InstanceInvokeExpr> invokeExprs = recvToInvokeExprs.get(node);
        if(invokeExprs.isEmpty()) throw new RuntimeException("No method invoked on the receiver where it should not");
        return invokeExprs.stream().allMatch(invokeExpr -> calleeCache.containsKey(obj, invokeExpr));
    }


    private final TwoKeyMap<AllocNode, InvokeExpr, SootMethod> calleeCache = Maps.newTwoKeyMap();

    public void addCalleeCache(AllocNode recvObj, InvokeExpr invokeExpr, SootMethod callee){
        if(calleeCache.containsKey(recvObj, invokeExpr)){
            throw new RuntimeException("Callee Cache already contains the key");
        }
        calleeCache.put(recvObj, invokeExpr, callee);
    }
    public SootMethod resolveCallee(AllocNode recvObj, InvokeExpr invokeExpr){
        return calleeCache.get(recvObj, invokeExpr);
    }


    public void addArgToParamToRecvValue(Node arg, Node param, Value recvValue){
        if(arg instanceof ContextVarNode contextVarNode){
            arg = contextVarNode.base();
        }
        if(param instanceof ContextVarNode contextVarNode){
            param = contextVarNode.base();
        }

        if(arg instanceof LocalVarNode argVar && param instanceof LocalVarNode paramVar && recvValue instanceof Local localRecv){

            if(!argToParamToRecvValue.containsKey(argVar, paramVar)){
                argToParamToRecvValue.put(argVar, paramVar, recvValue);
            } else {
                Set<Value> existingValues = argToParamToRecvValue.get(argVar, paramVar);
                if(existingValues.size() < 2){
                    argToParamToRecvValue.put(argVar, paramVar, recvValue);
                }else{
                    // If there are already 2 or more values, we remove those whose local number is greater than the new one
                    // we sort the existing values with the new one by local number, then keep the first two
                    List<Value> allValues = new ArrayList<>(existingValues);
                    allValues.add(recvValue);
                    allValues = allValues.stream().sorted(Comparator.comparingInt(v -> ((Local)v).getNumber())).collect(Collectors.toList());
                    argToParamToRecvValue.removeAll(argVar, paramVar);
                    argToParamToRecvValue.put(argVar, paramVar, allValues.get(0));
                    argToParamToRecvValue.put(argVar, paramVar, allValues.get(1));
                }
            }
            return;
        }

    }

    public Set<Value> getRecvValueOfArgAndParam(LocalVarNode arg, LocalVarNode param){
        return argToParamToRecvValue.get(arg, param);
    }


    public Set<SootMethod> bfsReachable(SootMethod start, boolean isCaller, boolean onlyStatic){
        Set<SootMethod> ret = Sets.newSet();
        Queue<SootMethod> queue = new ArrayDeque<>();
        queue.add(start);
        while(!queue.isEmpty()){
            SootMethod current = queue.poll();
            Set<SootMethod> neighbors = isCaller ? getCallersOf(current) : getCalleesOf(current);
            for(SootMethod neighbor: neighbors){
                if(onlyStatic && !neighbor.isStatic()){
                    continue;
                }
                if(!ret.contains(neighbor)){
                    ret.add(neighbor);
                    queue.add(neighbor);
                }
            }
        }
        return ret;
    }

    public boolean connectedStaticMtds(SootMethod mtd1, SootMethod mtd2){
            return mtd1.equals(mtd2) || bfsReachable(mtd1, true, true).contains(mtd2) || bfsReachable(mtd1, false, true).contains(mtd2);
    }


    public boolean hasEmptyCtx(AllocNode o) {
        SootMethod m = o.getMethod();
        if (m == null || !m.isStatic()) return false;
        // recusrively find the callers of m, and if there is any that is cinit, return true;
        return bfsReachable(m, true, true).stream().anyMatch(SootMethod::isStaticInitializer);
    }

}
