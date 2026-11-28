package org.clyze.doop.ptatoolkit.moon.doop;

import org.clyze.doop.ptatoolkit.moon.doop.invoke.SpecialInvokeExp;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.StaticInvokeExp;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.VirtualInvokeExp;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.clyze.doop.util.collection.twokeymultimap.ConcurrentTwoKeyMultiMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiHashMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiMap;

import java.util.*;

public class DoopCallGraph {

    private final DoopPointsToAnalysisForMoon pta;
    public DoopCallGraph(DoopPointsToAnalysisForMoon pta){
        this.pta = pta;
    }

    private final Set<Method> reachableMethods = new HashSet<>();

    private final MultiMap<CallSite, Method> callEdges = new MultiHashMap<>();

    private final Map<CallSite, Method> invokeSiteToContainer = new HashMap<>();
    private final Map<String, CallSite> invokeStringToCallSite = new HashMap<>();
    private final TwoKeyMultiMap<Method, Object, Method> calleeToCtxAndCaller = new TwoKeyMultiHashMap<>();
    private final TwoKeyMultiMap<VFGVarNode, VFGVarNode, VFGVarNode> argToParamToRecvValue = new ConcurrentTwoKeyMultiMap<>();
    public void addReachable(Method method){
        reachableMethods.add(method);
    }

    public void addCalleeToCtxAndCaller(Method callee, Obj ctx, Method caller) {
        calleeToCtxAndCaller.put(callee, ctx, caller);
    }

    public MultiMap<Object, Method> usageCtxAndCallerOf(Method callee) {
        return calleeToCtxAndCaller.get(callee);
    }

    public void addArgToParamToRecvValue(VFGVarNode argVar, VFGVarNode paramVar, VFGVarNode recvVar){
        if(!argToParamToRecvValue.containsKey(argVar, paramVar)){
            argToParamToRecvValue.put(argVar, paramVar, recvVar);
        } else {
            Set<VFGVarNode> existingValues = argToParamToRecvValue.get(argVar, paramVar);
            if(existingValues.size() < 2){
                argToParamToRecvValue.put(argVar, paramVar, recvVar);
            }
        }
    }

    public Set<VFGVarNode> getRecvValueOfArgToParam(VFGVarNode argVar, VFGVarNode paramVar){
        return argToParamToRecvValue.get(argVar, paramVar);
    }


    public void addVirtualCallSite(String invokeSite, Method container, Variable baseVar,
                                   Map<Integer, Variable> args, Variable returnVar){
        CallSite cs = new VirtualInvokeExp(invokeSite, baseVar, args, returnVar);
        invokeSiteToContainer.put(cs, container);
        invokeStringToCallSite.put(invokeSite, cs);
    }

    public void addSpecialCallSite(String invokeSite, Method container, Variable baseVar,
                                   Map<Integer, Variable> args, Variable returnVar){
        CallSite cs = new SpecialInvokeExp(invokeSite, baseVar, args, returnVar);
        invokeSiteToContainer.put(cs, container);
        invokeStringToCallSite.put(invokeSite, cs);
    }

    public void addStaticCallSite(String invokeSite, Method container,
                                  Map<Integer, Variable> args, Variable returnVar){
        CallSite cs = new StaticInvokeExp(invokeSite, args, returnVar);
        invokeSiteToContainer.put(cs, container);
        invokeStringToCallSite.put(invokeSite, cs);
    }



    public Method getContainerOfInvokeSite(String invokeSite){
        CallSite cs = invokeStringToCallSite.get(invokeSite);
        return invokeSiteToContainer.get(cs);
    }

    public Method getContainerOfCallSite(CallSite cs){
        return invokeSiteToContainer.get(cs);
    }


    public void addCallEdge(String invokeSite, Method callee){
        CallSite cs = invokeStringToCallSite.get(invokeSite);
        callEdges.put(cs, callee);
    }


    public MultiMap<CallSite, Method> getCallEdges() {
        return callEdges;
    }

    public Set<Method> getCallersOf(Method callee){
        return pta.callersOf(callee);
    }


    public Set<Method> getCalleesOf(Method caller){
        return pta.calleesOf(caller);
    }

    public Set<Method> getReachableMethods() {
        return reachableMethods;
    }



    public Set<Method> bfsReachable(Method start, boolean isCaller, boolean onlyStatic){
        Set<Method> ret = new HashSet<>();
        Queue<Method> queue = new ArrayDeque<>();
        queue.add(start);
        while(!queue.isEmpty()){
            Method current = queue.poll();
            Set<Method> neighbors = isCaller ? getCallersOf(current) : getCalleesOf(current);
            for(Method neighbor: neighbors){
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

    public boolean connectedStaticMtds(Method mtd1, Method mtd2){
        return mtd1.equals(mtd2) || bfsReachable(mtd1, true, true).contains(mtd2) || bfsReachable(mtd1, false, true).contains(mtd2);
    }

    public boolean calledByCinit(Method m){
        return bfsReachable(m, true, true).stream().anyMatch(m1 -> m1.toString().contains("<clinit>"));
    }
    
}
