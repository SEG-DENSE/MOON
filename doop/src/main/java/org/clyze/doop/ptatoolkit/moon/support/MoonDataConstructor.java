package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceCallSite;
import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceMethod;
import org.clyze.doop.ptatoolkit.doop.basic.DoopStaticMethod;
import org.clyze.doop.ptatoolkit.moon.Options;
import org.clyze.doop.ptatoolkit.moon.doop.*;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.InstanceCallSite;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.SpecialInvokeExp;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.StaticInvokeExp;
import org.clyze.doop.ptatoolkit.moon.doop.invoke.VirtualInvokeExp;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Method;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;
import org.clyze.doop.ptatoolkit.util.Pair;
import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyHashMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyMap;

import java.util.*;
import java.util.stream.Collectors;

public class MoonDataConstructor {


    private final VFG vfgForField = new VFG();
    private final VFG vfgForObj = new VFG();

    private final DoopPointsToAnalysisForMoon pta;

    private final FieldRecorder fieldRecorder;
    private final FieldFlowRecorder fieldFlowRecorder;
    private final Set<VFGVarNode> allocatedVars = new HashSet<>();
    private final DoopCallGraph callGraph;
    private final MultiMap<Obj, Method> objToInvokedMethods = new ConcurrentMultiMap<>();
    private final MultiMap<Method, Obj> methodToRecvObjs = new ConcurrentMultiMap<>();
    private final VFGNodeFactory vfgNodeFactory = new VFGNodeFactory();
    private DirectedGraph<Obj> oag;
    private final KeyTypeCollector keyTypeCollector;
    private final ContainerCollector containerCollector;
    private final FieldPointsToGraph fieldPointsToGraph;
    public MoonDataConstructor(DoopPointsToAnalysisForMoon pta) {
        this.pta = pta;
        this.callGraph = pta.getCallGraph();
        this.fieldRecorder = new FieldRecorder(pta.getArrayIndex());
        this.fieldPointsToGraph = new FieldPointsToGraph(pta);
        this.fieldFlowRecorder = new FieldFlowRecorder(pta, fieldRecorder, vfgForObj, objToInvokedMethods,
                vfgNodeFactory, !fieldPointsToGraph.isValid());

        TypeSystem typeSystem = pta.getTypeSystem();
        keyTypeCollector = new KeyTypeCollector(fieldRecorder, pta, typeSystem);
        containerCollector = new ContainerCollector(pta, fieldRecorder, fieldFlowRecorder, keyTypeCollector);

    }

    public MoonDataStructure analyze() {

        List<Runnable> tasks = Arrays.asList(
                this::buildObjAndInvokeToCallee,
                this::buildObjectAllocationGraph,
                () -> Timer.runAndCount(this::buildOag, "buildOAG"),
                () -> Timer.runAndCount(this::addExtraFlow, "addExtraFlow"),
                () -> keyTypeCollector.run(pta.allObjects()),
                () -> fieldFlowRecorder.build(this.keyTypeCollector),
                containerCollector::collect
        );

        for (Runnable task : tasks) {
            task.run();
        }


        return new MoonDataStructure(oag, vfgForField, vfgForObj, fieldRecorder, fieldFlowRecorder, methodToRecvObjs, keyTypeCollector,
                objToInvokedMethods, allocatedVars, containerCollector.containerToFields.keySet(), fieldPointsToGraph, pta, vfgNodeFactory);
    }



    private void buildObjectAllocationGraph() {
        final String PREDS = "Predecessors";
        final String SUCCS = "Successors";
        for (Obj obj : objToInvokedMethods.keySet()) {
            if (!TypeSystem.isConcernedType(obj)) continue;
            for (Method method : objToInvokedMethods.get(obj)) {
                for (Obj allocatedObj : pta.objectsAllocatedIn(method)) {
                    if (!TypeSystem.isReferenceType(allocatedObj)) continue;
                    obj.addToAttributeSet(SUCCS, allocatedObj);
                    allocatedObj.addToAttributeSet(PREDS, obj);
                }
            }
        }
        this.oag = new DirectedGraph<Obj>() {

            @Override
            public Collection<Obj> allNodes() {
                return pta.allObjects();
            }

            @Override
            public Set<Obj> predsOf(Obj obj) {
                return obj.getAttributeSet(PREDS);
            }

            @Override
            public Set<Obj> succsOf(Obj obj) {
                return obj.getAttributeSet(SUCCS);
            }
        };
    }

    private void buildOag() {


        pta.returnVFGEdgeIterator().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode fromNode = getVarNode(from);
            VFGVarNode toNode = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.RETURN, fromNode, toNode);
        });

        pta.paramPassingVFGEdgeIterator().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode fromNode = getVarNode(from);
            VFGVarNode toNode = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.PARAMETER_PASSING, fromNode, toNode);
        });


        pta.localAssignVFGEdgeIterator().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode fromNode = getVarNode(from);
            VFGVarNode toNode = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.LOCAL_ASSIGN, fromNode, toNode);
            vfgForObj.addSimpleFlowEdge(FlowKind.LOCAL_ASSIGN, fromNode, toNode);
        });


        pta.instanceStoreIterator().forEachRemaining(triple -> {
            Obj obj = triple.getFirst();
            Field field = triple.getThird();
            Variable var = triple.getSecond();
            VFGInstanceFieldNode ctxField = getInstanceFieldNode(obj, field);
            VFGVarNode varNode = getVarNode(var);
            vfgForField.addSimpleFlowEdge(FlowKind.INSTANCE_STORE, varNode, ctxField);
        });

        pta.instanceArrayStoreIterator().forEachRemaining(pair -> {
            Variable storedVar = pair.getFirst();
            Obj array = pair.getSecond();
            Field arrayIndex = pta.getArrayIndex();
            VFGInstanceFieldNode ctxField = getInstanceFieldNode(array, arrayIndex);
            VFGVarNode varNode = getVarNode(storedVar);
            vfgForField.addSimpleFlowEdge(FlowKind.INSTANCE_STORE, varNode, ctxField);
        });

        pta.instanceLoadIterator().forEachRemaining(triple -> {
            Variable loadedToVar = triple.getFirst();
            Obj obj = triple.getSecond();
            Field field = triple.getThird();
            VFGInstanceFieldNode ctxField = getInstanceFieldNode(obj, field);
            VFGVarNode varNode = getVarNode(loadedToVar);
            vfgForField.addSimpleFlowEdge(FlowKind.INSTANCE_LOAD, ctxField, varNode);
        });

        pta.instanceArrayLoadIterator().forEachRemaining(pair -> {
            Variable loadedToVar = pair.getSecond();
            Obj array = pair.getFirst();
            Field arrayIndex = pta.getArrayIndex();
            VFGInstanceFieldNode ctxField = getInstanceFieldNode(array, arrayIndex);
            VFGVarNode varNode = getVarNode(loadedToVar);
            vfgForField.addSimpleFlowEdge(FlowKind.INSTANCE_LOAD, ctxField, varNode);
        });


        pta.thisAssignItr().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode fromNode = getVarNode(from);
            VFGVarNode toNode = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.THIS_PASSING, fromNode, toNode);
        });
    }

    private void addExtraFlow() {

        // static store
        pta.staticStoreVFGEdgeIterator().forEachRemaining(triple -> {
            Variable from = triple.getFirst();
            Field field = triple.getSecond();

            VFGVarNode fromVar = getVarNode(from);
            VFGStaticFieldNode toField = getStaticFieldNode(field);
            vfgForField.addSimpleFlowEdge(FlowKind.STATIC_STORE, fromVar, toField);
        });

        // static load
        pta.staticLoadVFGEdgeIterator().forEachRemaining(pair -> {
            Field field = pair.getFirst();
            Variable to = pair.getSecond();

            VFGVarNode toVar = getVarNode(to);
            VFGStaticFieldNode fromField = getStaticFieldNode(field);
            vfgForField.addSimpleFlowEdge(FlowKind.STATIC_LOAD, fromField, toVar);
        });

        // new
        pta.newVFGEdgeIterator().forEachRemaining(pair -> {
            Obj newObj = pair.getFirst();
            Variable to = pair.getSecond();

            try{
                VFGObjNode fromObj = getObjNode(newObj);
                VFGVarNode toVar = getVarNode(to);
                vfgForField.addSimpleFlowEdge(FlowKind.NEW, fromObj, toVar);
                vfgForObj.addSimpleFlowEdge(FlowKind.NEW, fromObj, toVar);
                allocatedVars.add(toVar);
            }catch (Exception e){
                
            }

        });


        for (Method method : pta.reachableMethods()) {
            for (Variable allParameter : method.getAllParameters()) {
                // include this if it's an instance method
                VFGVarNode paramNode = getVarNode(allParameter);
                vfgForObj.addSimpleFlowEdge(FlowKind.PARAMETER_PASSING, paramNode, paramNode);
            }

            for (Variable retVar : method.getRetVars()) {
                VFGVarNode retVarNode = getVarNode(retVar);
                vfgForObj.addSimpleFlowEdge(FlowKind.RETURN, retVarNode, retVarNode);
            }

            if (method instanceof DoopInstanceMethod) {
                Variable thisVar = ((DoopInstanceMethod)method).getThis();
                vfgForObj.recordThisVar(thisVar);


                // this part has to go before the "doHandleField" since it needs the this aliases info.
                Set<VFGVarNode> visited = new HashSet<>();
                Deque<VFGVarNode> worklist = new ArrayDeque<>();
                VFGVarNode thisVarNode = getVarNode(thisVar);
                worklist.add(thisVarNode);
                while (!worklist.isEmpty()) {
                    VFGVarNode current = worklist.poll();
                    visited.add(current);
                    for (VFGEdge outEdge : vfgForField.getSuccsOf(current)) {
                        if (outEdge.kind().equals(FlowKind.LOCAL_ASSIGN)) {
                            VFGVarNode succ = (VFGVarNode) outEdge.tgt();
                            if (!visited.contains(succ)) {
                                worklist.add(succ);
                            }
                        }
                    }
                }
                thisVarNode.setThisAliases(visited);
            }
        }


        TwoKeyMap<Method, Variable, Field> instanceStoresWithArr = new TwoKeyHashMap<>();
        TwoKeyMap<Method, Variable, Field> instanceLoadsWithArr = new TwoKeyHashMap<>();

        // field store
        pta.fieldStoreVFGEdgeIterator().forEachRemaining(triple -> {
            Variable from = triple.getFirst();
            Field field = triple.getSecond();
            Variable base = triple.getThird();

            VFGVarNode fromVar = getVarNode(from);
            VFGVarNode baseVar = getVarNode(base);
            vfgForField.addFieldFlowEdge(FlowKind.FIELD_STORE,
                    fromVar, baseVar, field);
            vfgForObj.addFieldFlowEdge(FlowKind.FIELD_STORE,
                    fromVar, baseVar, field);
            fieldRecorder.putStore(baseVar, field, fromVar);

            Method inMethod = pta.methodOf(from);
            if (!inMethod.equals(pta.methodOf(base)))
                throw new RuntimeException("Expected the same method for the variable and the base of field store. Found " + inMethod + " and " + pta.methodOf(base));
            instanceStoresWithArr.put(inMethod, base, field);
        });


        // field load
        pta.fieldLoadVFGEdgeIterator().forEachRemaining(triple -> {
            Variable base = triple.getFirst();
            Field field = triple.getSecond();
            Variable to = triple.getThird();

            VFGVarNode toVar = getVarNode(to);
            VFGVarNode baseVar = getVarNode(base);
            vfgForField.addFieldFlowEdge(FlowKind.FIELD_LOAD,
                    baseVar, toVar, field);
            vfgForObj.addFieldFlowEdge(FlowKind.FIELD_LOAD,
                    baseVar, toVar, field);
            fieldRecorder.putLoad(baseVar, field, toVar);

            Method inMethod = pta.methodOf(to);
            if (!inMethod.equals(pta.methodOf(base)))
                throw new RuntimeException("Expected the same method for the variable and the base of field load. Found " + inMethod + " and " + pta.methodOf(base));
            instanceLoadsWithArr.put(inMethod, base, field);
        });

        doHandleField(instanceStoresWithArr, true);
        doHandleField(instanceLoadsWithArr, false);





        // virtual call store
        pta.virtualCallStoreVFGEdgeIterator().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode arg = getVarNode(from);
            VFGVarNode receiver = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.CALL_STORE, arg, receiver);
            vfgForObj.addSimpleFlowEdge(FlowKind.CALL_STORE, arg, receiver);
        });
        // virtual call load
        pta.virtualCallLoadVFGEdgeIterator().forEachRemaining(pair -> {
            Variable receiver = pair.getFirst();
            Variable retDest = pair.getSecond();
            VFGVarNode receiverNode = getVarNode(receiver);
            VFGVarNode retDestNode = getVarNode(retDest);
            vfgForField.addSimpleFlowEdge(FlowKind.CALL_LOAD, receiverNode, retDestNode);
            vfgForObj.addSimpleFlowEdge(FlowKind.CALL_LOAD, receiverNode, retDestNode);
        });
        // special call store
        pta.specialCallStoreVFGEdgeIterator().forEachRemaining(pair -> {
            Variable from = pair.getFirst();
            Variable to = pair.getSecond();
            VFGVarNode arg = getVarNode(from);
            VFGVarNode receiver = getVarNode(to);
            vfgForField.addSimpleFlowEdge(FlowKind.CALL_STORE, arg, receiver);
        });
        // special call load
        pta.specialCallLoadVFGEdgeIterator().forEachRemaining(pair -> {
            Variable receiver = pair.getFirst();
            Variable retDest = pair.getSecond();
            VFGVarNode receiverNode = getVarNode(receiver);
            VFGVarNode retDestNode = getVarNode(retDest);
            vfgForField.addSimpleFlowEdge(FlowKind.CALL_LOAD, receiverNode, retDestNode);
        });



        MultiMap<CallSite, Method> callEdges = pta.getCallGraph().getCallEdges();
        for (CallSite callSite : callEdges.keySet()) {
            if (callSite instanceof SpecialInvokeExp || callSite instanceof StaticInvokeExp) {
                for (Method callee : callEdges.get(callSite)) {
                    inlineForMatchObjTraversal(callSite, callee);
                }
            } else if (callSite instanceof VirtualInvokeExp) {
            } else {
                throw new RuntimeException("Unexpected call site type: " + callSite.getClass());
            }


            if (callSite instanceof InstanceCallSite) {
                InstanceCallSite instanceCallSite = (InstanceCallSite) callSite;
                Variable baseV = instanceCallSite.getBase();
                VFGVarNode baseVarNode = getVarNode(baseV);
                for (Method callee : callEdges.get(callSite)) {
                    getArgParamPair(callSite, callee).forEach(pair -> {
                        VFGVarNode argVar = pair.getFirst();
                        VFGVarNode paramVar = pair.getSecond();
                        callGraph.addArgToParamToRecvValue(argVar, paramVar, baseVarNode);
                    });
                }
            }
        }

    }


    private void doHandleField(TwoKeyMap<Method, Variable, Field> instanceFieldAccesses, boolean isStore) {
        for (Method method : instanceFieldAccesses.keySet()) {
            Set<VFGVarNode> thisAliases;
            if (method instanceof DoopInstanceMethod) {
                DoopInstanceMethod doopInstanceMethod = (DoopInstanceMethod) method;
                VFGVarNode thisVarNode = getVarNode(doopInstanceMethod.getThis());
                thisAliases = thisVarNode.getThisAliases();
                if (thisAliases.isEmpty() || !thisAliases.contains(thisVarNode))
                     throw new RuntimeException("Expected the this variable node to be in its own this alias set. Found " + thisAliases + " for method " + method);
            } else {
                thisAliases = Collections.emptySet();
            }

            Map<Variable, Field> operations = instanceFieldAccesses.get(method);
            operations.forEach((baseVar, field) -> {
                VFGVarNode baseVarNode = getVarNode(baseVar);
                boolean isNonThisBase = !thisAliases.contains(baseVarNode);
                for (Obj obj : pta.pointsToSetOf(baseVar)) {
                    if (!TypeSystem.isConcernedType(obj)) continue;
                    if (!fieldPointsToGraph.validInstanceField(obj, field)) continue;
                    fieldRecorder.recordObjToField(obj, field);
                    if (isNonThisBase) {
                        if (isStore) {
                            fieldFlowRecorder.objToNonThisFieldStore.put(obj, field, baseVarNode);
                        } else {
                            fieldFlowRecorder.objToNonThisFieldLoad.put(obj, field, baseVarNode);
                            fieldFlowRecorder.hasNonThisFieldLoad.add(field);
                        }
                    }
                }
            });

        }
    }


    private List<Pair<VFGVarNode, VFGVarNode>> getArgParamPair(CallSite callSite, Method callee) {
        List<Pair<VFGVarNode, VFGVarNode>> argParamPairs = new ArrayList<>();
        for (Integer idx : callSite.getArgs().keySet()) {
            Variable arg = callSite.getArgs().get(idx);
            VFGVarNode argVar = getVarNode(arg);
            Variable param = callee.getParameter(idx);
            if (param == null) {
                // probably reflection call, where in doop, the indices of param and arg are different.
                param = callee.getParameter(idx - 1);
                if (param == null) {
                    if (Options.isDebug)
                        System.err.println("ERROR: cannot find parameter for call site " + callSite);
                    continue;
                }
            }
            VFGVarNode paramVar = getVarNode(param);

            if (!vfgForField.hasEdge(argVar, paramVar, FlowKind.PARAMETER_PASSING)) {
                if (Options.isDebug)
                    System.err.println("An expected PARAMETER_PASSING edge is missing probably because of this is a reflection call, and we explicitly add it for now.");
                vfgForField.addSimpleFlowEdge(FlowKind.PARAMETER_PASSING, argVar, paramVar);
            }

            argParamPairs.add(new Pair<>(argVar, paramVar));
        }

        return argParamPairs;
    }
    private void inlineForMatchObjTraversal(CallSite callSite, Method callee) {
        if (!(callSite instanceof SpecialInvokeExp || callSite instanceof StaticInvokeExp))
            throw new RuntimeException("Only special and static calls are inlined for VFGForObj");
        if (
                (callSite instanceof SpecialInvokeExp && !(callee instanceof DoopInstanceMethod))
                || (callSite instanceof StaticInvokeExp && !(callee instanceof DoopStaticMethod))
        ) {
            if (Options.isDebug)
                System.err.println("Warning: Invalid method call, skip");
            return;
        }
        Method caller = callGraph.getContainerOfCallSite(callSite);
        vfgForObj.recordInlineMethod(callee, caller);



        // handle arg -> param
        getArgParamPair(callSite, callee).forEach(pair -> {
            VFGVarNode argVar = pair.getFirst();
            VFGVarNode paramVar = pair.getSecond();
            vfgForObj.addSimpleFlowEdge(FlowKind.LOCAL_ASSIGN, argVar, paramVar);
        });

        // handle return
        Optional<Variable> resultVar = callSite.getResultVar();
        if (resultVar.isPresent()) {
            VFGVarNode resultVarNode = getVarNode(resultVar.get());
            Collection<Variable> retVars = callee.getRetVars();
            if (retVars.isEmpty()) {
                if (Options.isDebug)
                    System.err.println("Warning: Absent while expected return variable for method " + callee + " probably exception throwing.");
            }
            for (Variable retVar : retVars) {
                VFGVarNode returnVarNode = getVarNode(retVar);
                vfgForObj.addSimpleFlowEdge(FlowKind.LOCAL_ASSIGN, returnVarNode, resultVarNode);
            }
        }


        // handle this
        if (callSite instanceof SpecialInvokeExp) {
            SpecialInvokeExp specialInvokeExp = (SpecialInvokeExp) callSite;
            Variable base = specialInvokeExp.getBase();
            VFGVarNode baseVarNode = getVarNode(base);
            Variable thisVar = ((DoopInstanceMethod) callee).getThis();
            VFGVarNode thisVarNode = getVarNode(thisVar);
            vfgForObj.addSimpleFlowEdge(FlowKind.LOCAL_ASSIGN, baseVarNode, thisVarNode);
        }
    }


    private void buildObjAndInvokeToCallee() {
        pta.allObjects().parallelStream().forEach(obj -> {
            if (!TypeSystem.isConcernedType(obj)) return;
            Set<Method> methods = new HashSet<>();
            Queue<Method> queue = new LinkedList<>(pta.methodsInvokedOn(obj));

            while (!queue.isEmpty()) {
                Method method = queue.poll();
                methods.add(method);

                /* Propagate to all static methods called by method invoked on obj */
                pta.calleesOf(method).stream()
                        .filter(m -> m.isStatic() && !methods.contains(m))
                        .forEach(queue::offer);
            }
            objToInvokedMethods.putAll(obj, methods);
            for (Method method : methods) {
                methodToRecvObjs.put(method, obj);
            }
        });
    }


    // helper methods to get VFG nodes.
    private VFGObjNode getObjNode(Obj obj) {
        if (!TypeSystem.isReferenceType(obj)) {
            throw new RuntimeException("Unexpected type of object node: " + obj.getType());
        }
        return vfgNodeFactory.getObjNode(obj);
    }

    private VFGStaticFieldNode getStaticFieldNode(Field field) {
        return vfgNodeFactory.getStaticFieldNode(field);
    }

    private VFGVarNode getVarNode(Variable var) {
        return vfgNodeFactory.getVarNode(var);
    }

    private VFGInstanceFieldNode getInstanceFieldNode(Obj base, Field field) {
        return vfgNodeFactory.getInstanceFieldNode(base, field);
    }



    public class MoonDataStructure {

        private final DirectedGraph<Obj> oag;
        private final VFG vfgForField;
        private final VFG vfgForObj;
        private final FieldRecorder fieldRecorder;
        private final FieldFlowRecorder fieldFlowRecorder;
        private final MultiMap<Method, Obj> mthToRecvObj;
        private final KeyTypeCollector keyTypeCollector;
        private final MultiMap<Obj, Method> objToIvkMtds;
        private final Set<VFGVarNode> allocatedVars;
        private final Set<Obj> containers;
        private final FieldPointsToGraph fieldPointsToGraph;
        private final DoopPointsToAnalysisForMoon pta;
        private final VFGNodeFactory vfgNodeFactory;

        public MoonDataStructure(DirectedGraph<Obj> oag,
                                 VFG vfgForField,
                                 VFG vfgForObj,
                                 FieldRecorder fieldRecorder,
                                 FieldFlowRecorder fieldFlowRecorder,
                                 MultiMap<Method, Obj> mthToRecvObj,
                                 KeyTypeCollector keyTypeCollector,
                                 MultiMap<Obj, Method> objToIvkMtds,
                                 Set<VFGVarNode> allocatedVars,
                                 Set<Obj> containers,
                                 FieldPointsToGraph fieldPointsToGraph,
                                 DoopPointsToAnalysisForMoon pta,
                                 VFGNodeFactory vfgNodeFactory) {
            this.oag = oag;
            this.vfgForField = vfgForField;
            this.vfgForObj = vfgForObj;
            this.fieldRecorder = fieldRecorder;
            this.fieldFlowRecorder = fieldFlowRecorder;
            this.mthToRecvObj = mthToRecvObj;
            this.keyTypeCollector = keyTypeCollector;
            this.objToIvkMtds = objToIvkMtds;
            this.allocatedVars = allocatedVars;
            this.containers = containers;
            this.fieldPointsToGraph = fieldPointsToGraph;
            this.pta = pta;
            this.vfgNodeFactory = vfgNodeFactory;
        }

        public DirectedGraph<Obj> oag() {
            return oag;
        }

        public VFG vfgForField() {
            return vfgForField;
        }

        public VFG vfgForObj() {
            return vfgForObj;
        }

        public FieldRecorder fieldRecorder() {
            return fieldRecorder;
        }

        public FieldFlowRecorder fieldFlowRecorder() {
            return fieldFlowRecorder;
        }

        public MultiMap<Method, Obj> mthToRecvObj() {
            return mthToRecvObj;
        }

        public KeyTypeCollector keyTypeCollector() {
            return keyTypeCollector;
        }

        public MultiMap<Obj, Method> objToIvkMtds() {
            return objToIvkMtds;
        }

        public Set<VFGVarNode> allocatedVars() {
            return allocatedVars;
        }

        public Set<Obj> containers() {
            return containers;
        }

        public FieldPointsToGraph fieldPointsToGraph() {
            return fieldPointsToGraph;
        }

        public DoopPointsToAnalysisForMoon pta() {
            return pta;
        }

        public VFGNodeFactory vfgNodeFactory() {
            return vfgNodeFactory;
        }
    }
}
