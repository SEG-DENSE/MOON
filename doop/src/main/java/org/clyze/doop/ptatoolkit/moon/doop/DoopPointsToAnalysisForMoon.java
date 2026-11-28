package org.clyze.doop.ptatoolkit.moon.doop;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import org.clyze.doop.ptatoolkit.doop.DataBase;
import org.clyze.doop.ptatoolkit.doop.factory.*;
import org.clyze.doop.ptatoolkit.moon.Options;
import org.clyze.doop.ptatoolkit.moon.doop.field.DoopRichField;
import org.clyze.doop.ptatoolkit.moon.doop.field.RichFieldFactory;
import org.clyze.doop.ptatoolkit.moon.doop.type.RichTypeFactory;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.pta.basic.*;


import org.clyze.doop.ptatoolkit.Global;
import org.clyze.doop.ptatoolkit.doop.Query;
import org.clyze.doop.ptatoolkit.util.*;
import org.clyze.doop.ptatoolkit.util.Timer;
import org.clyze.doop.util.collection.twokeymap.TwoKeyHashMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyMap;


import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.clyze.doop.ptatoolkit.moon.doop.Attribute.*;

public class DoopPointsToAnalysisForMoon {

    private final DataBase db;
    private Set<Obj> allObjs;

    private List<Pair<Variable, Variable>> thisAssign;
    private Map<Method, Set<Method>> methodNeighborMap;
    private Map<Method, Integer> methodTotalVPTMap;
    private BiMap<Method, Integer> methodIdMap;
    // The following factories may be used by iterators
    private VariableFactory varFactory;
    public ObjFactory objFactory;
    public TypeFactory typeFactory;
    private final Set<String> specialObjects = new HashSet<>();
    private RichFieldFactory fieldFactory;
    public final Field arrayIndex;


    private final DoopCallGraph callGraph = new DoopCallGraph(this);
    private TypeSystem typeSystem;
    public DoopPointsToAnalysisForMoon(String dbPath) {
        this.db = new DataBase(new File(dbPath));
        init();
        arrayIndex = fieldFactory.get("@ARRAY_INDEX");
    }

    public Field getArrayIndex() {
        return arrayIndex;
    }

    private void init() {
        typeFactory = new RichTypeFactory(db);
        varFactory = new VariableFactory();
        objFactory = new ObjFactory(db, typeFactory);
        fieldFactory = new RichFieldFactory(typeFactory, db);

        MethodFactory mtdFactory = new MethodFactory(db, varFactory);

        typeSystem = new TypeSystem(typeFactory, db);

        buildCallees(mtdFactory, varFactory);

        // compute the objects allocated in each method
        db.query(Query.SPECIAL_OBJECTS).forEachRemaining(
                list -> specialObjects.add(list.get(0)));


        buildVarAndStaticFieldPointsToSet(varFactory, objFactory);
        computeAllocatedObjects(objFactory, mtdFactory);
        buildMethodsInvokedOnObjects(mtdFactory);
        buildReceiverObjects();
        buildDeclaredVariables(mtdFactory, varFactory);
        buildDeclaringType(mtdFactory, typeFactory);
        buildVarType();

        registerReturnVars();
    }

    private void registerReturnVars() {
        returnVarIterator().forEachRemaining(var ->
                var.setAttribute(IS_RETURN_VAR, true));
    }

    public boolean isReturnVar(Variable var) {
        return Objects.equals(var.getAttribute(IS_RETURN_VAR), true);
    }



    public DoopCallGraph getCallGraph() {
        return callGraph;
    }

    public TypeSystem getTypeSystem() {
        return typeSystem;
    }

    public Iterator<Pair<Variable, Obj>> instanceArrayStoreIterator() {
        return new Iterator<Pair<Variable, Obj>>() {

            private final Iterator<List<String>> iter = db.query(Query.INSTANCE_ARRAY_STORE_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Obj> next() {
                if (iter.hasNext()) {
                    List<String> load = iter.next();
                    Variable from = varFactory.get(load.get(0));
                    Obj array = objFactory.get(load.get(1));
                    return new Pair<>(from, array);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Obj, Variable>> instanceArrayLoadIterator() {
        return new Iterator<Pair<Obj, Variable>>() {

            private final Iterator<List<String>> iter = db.query(Query.INSTANCE_ARRAY_LOAD_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Obj, Variable> next() {
                if (iter.hasNext()) {
                    List<String> store = iter.next();
                    Obj array = objFactory.get(store.get(0));
                    Variable to = varFactory.get(store.get(1));
                    return new Pair<>(array, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }


    public Iterator<Triple<Variable, Obj, Field>> instanceLoadIterator() {
        return new Iterator<Triple<Variable, Obj, Field>>() {

            private Iterator<List<String>> loadIter =
                    db.query(Query.INSTANCE_FIELD_LOAD_EDGE);

            @Override
            public boolean hasNext() {
                return loadIter.hasNext();
            }

            @Override
            public Triple<Variable, Obj, Field> next() {
                if (loadIter.hasNext()) {
                    List<String> load = loadIter.next();
                    Variable to = varFactory.get(load.get(0));
                    Obj base = objFactory.get(load.get(1));
                    Field field = fieldFactory.get(load.get(2));
                    return new Triple<>(to, base, field);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Triple<Obj, Variable, Field>> instanceStoreIterator() {
        return new Iterator<Triple<Obj, Variable, Field>>() {

            private Iterator<List<String>> storeIter =
                    db.query(Query.INSTANCE_FIELD_STORE_EDGE);

            @Override
            public boolean hasNext() {
                return storeIter.hasNext();
            }

            @Override
            public Triple<Obj, Variable, Field> next() {
                if (storeIter.hasNext()) {
                    List<String> store = storeIter.next();
                    Obj base = objFactory.get(store.get(0));
                    Field field = fieldFactory.get(store.get(1));
                    Variable from = varFactory.get(store.get(2));
                    return new Triple<>(base, from, field);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }


    // 1.7 field load and array load
    public Iterator<Triple<Variable, Field, Variable>> fieldLoadVFGEdgeIterator() {
        return new Iterator<Triple<Variable, Field, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.FIELD_LOAD_VFG_EDGE);
            private Iterator<List<String>> arriter =
                    db.query(Query.ARRAY_LOAD_VFG_EDGE);


            @Override
            public boolean hasNext() {
                return iter.hasNext() || arriter.hasNext();
            }

            @Override
            public Triple<Variable, Field, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    Field field = fieldFactory.get(edge.get(2));
                    return new Triple<>(from, field, to);
                } else if (arriter.hasNext()) {
                    List<String> edge = arriter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    Field field = arrayIndex;
                    return new Triple<>(from, field, to);
                }else {
                    throw new NoSuchElementException();
                }
            }
        };
    }


    // field store and array store
    public Iterator<Triple<Variable, Field, Variable>> fieldStoreVFGEdgeIterator() {
        return new Iterator<Triple<Variable, Field, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.FIELD_STORE_VFG_EDGE);
            private Iterator<List<String>> arrIter =
                    db.query(Query.ARRAY_STORE_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext() || arrIter.hasNext();
            }

            @Override
            public Triple<Variable, Field, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    Field field = fieldFactory.get(edge.get(2));
                    return new Triple<>(from, field, to);
                } else if (arrIter.hasNext()) {
                    List<String> edge = arrIter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    Field field = arrayIndex;
                    return new Triple<>(from, field, to);
                }else {
                    throw new NoSuchElementException();
                }
            }
        };
    }



    // 1.9 local assign
    public Iterator<Pair<Variable, Variable>> localAssignVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.LOCAL_ASSIGN_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    // 2.1 parameter passing
    public Iterator<Pair<Variable, Variable>> paramPassingVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.PARAM_PASSING_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    // 2.2 return
    public Iterator<Pair<Variable, Variable>> returnVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.RETURN_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Variable, Field>> staticStoreVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Field>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.STATIC_STORE_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Field> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Field field = fieldFactory.get(edge.get(1));
                    return new Pair<>(from, field);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Field, Variable>> staticLoadVFGEdgeIterator() {
        return new Iterator<Pair<Field, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.STATIC_LOAD_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Field, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Field field = fieldFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(field, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Obj, Variable>> newVFGEdgeIterator() {
        return new Iterator<Pair<Obj, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.OBJECT_ASSIGN);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Obj, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Obj obj = objFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(obj, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }



    public Iterator<Variable> returnVarIterator() {
        return new Iterator<Variable>() {
            private final Iterator<List<String>> iter =
                    db.query(Query.RETURN_VAR);
            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Variable next() {
                if (iter.hasNext()) {
                    List<String> list = iter.next();
                    return varFactory.get(list.get(0));
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }


    public Iterator<Pair<Variable, Variable>> virtualCallStoreVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.VIRTUAL_CALL_STORE_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Variable, Variable>> specialCallStoreVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.SPECIAL_CALL_STORE_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Variable, Variable>> virtualCallLoadVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.VIRTUAL_CALL_LOAD_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Iterator<Pair<Variable, Variable>> specialCallLoadVFGEdgeIterator() {
        return new Iterator<Pair<Variable, Variable>>() {

            private Iterator<List<String>> iter =
                    db.query(Query.SPECIAL_CALL_LOAD_VFG_EDGE);

            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Pair<Variable, Variable> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Variable from = varFactory.get(edge.get(0));
                    Variable to = varFactory.get(edge.get(1));
                    return new Pair<>(from, to);
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
    }

    public Optional<Iterator<Triple<Obj, Field, Obj>>> fieldPointsToIterator() {

        try {
            if (db.isTooLargeAFile(Query.Insens_InstanceFieldPointsTo, 25000000)){
                System.out.println("Warning: InstanceFieldPointsTo is too large (> 25 million) for moon data. Disabling field points-to iterator.");
                return Optional.empty();
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }


        return Optional.of(new Iterator<Triple<Obj, Field, Obj>>() {
            private Iterator<List<String>> iter =
                    db.query(Query.Insens_InstanceFieldPointsTo);
            private Iterator<List<String>> arrIter =
                    db.query(Query.Insens_ArrayPointsTo);
            @Override
            public boolean hasNext() {
                return iter.hasNext() || arrIter.hasNext();
            }

            @Override
            public Triple<Obj, Field, Obj> next() {
                if (iter.hasNext()) {
                    List<String> edge = iter.next();
                    Obj pointToObj = objFactory.get(edge.get(0));
                    Field field = fieldFactory.get(edge.get(1));
                    Obj baseObj = objFactory.get(edge.get(2));
                    return new Triple<>(baseObj, field, pointToObj);
                } else if (arrIter.hasNext()) {
                    List<String> edge = arrIter.next();
                    Obj pointToObj = objFactory.get(edge.get(0));
                    Obj baseObj = objFactory.get(edge.get(1));
                    return new Triple<>(baseObj, arrayIndex, pointToObj);
                } else {
                    throw new NoSuchElementException();
                }
            }
        });
    }





    private void buildCallees(MethodFactory mtdFactory, VariableFactory varFactory) {

        thisAssign = new LinkedList<>();

        Map<String, String> callBase = new HashMap<>();


        Set<String> virtualCallSites = new HashSet<>();
        Set<String> specialCallSites = new HashSet<>();
        Set<String> staticCallSites = new HashSet<>();

        db.query(Query.IS_VIRTUAL_METHOD_INVOCATION_INSN).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            virtualCallSites.add(callsiteStr);
        });
        db.query(Query.IS_SPECIAL_METHOD_INVOCATION_INSN).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            specialCallSites.add(callsiteStr);
        });
        db.query(Query.IS_STATIC_METHOD_INVOCATION_INSN).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            staticCallSites.add(callsiteStr);
        });
        db.query(Query.IS_SUPER_METHOD_INVOCATION_INSN).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            specialCallSites.add(callsiteStr);
        });

        db.query(Query.INST_CALL_RECV).forEachRemaining(list -> {
            String call = list.get(0);
            String baseVar = list.get(1);
            callBase.put(call, baseVar);
        });

        TwoKeyMap<String, Integer, Variable> argsOfCallSite = new TwoKeyHashMap<>();
        db.query(Query.ACTUAL_PARAM).forEachRemaining(list -> {
            int index = Integer.parseInt(list.get(0));
            String callsiteStr = list.get(1);
            String paramVarStr = list.get(2);
            Variable paramVar = varFactory.get(paramVarStr);
            argsOfCallSite.put(callsiteStr, index, paramVar);
        });

        Map<String, Variable> returnVarOfCallSite = new HashMap<>();
        db.query(Query.ASSIGN_RETURN_VALUE).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            String returnVarStr = list.get(1);
            Variable returnVar = varFactory.get(returnVarStr);
            returnVarOfCallSite.put(callsiteStr, returnVar);
        });

        db.query(Query.CALLSITEIN).forEachRemaining(list -> {
            String callSite = list.get(0);
            String methodSig = list.get(1);
            Method container = mtdFactory.get(methodSig);
            Map<Integer, Variable> args = argsOfCallSite.get(callSite);
            Variable returnVar = returnVarOfCallSite.get(callSite);
            if(virtualCallSites.contains(callSite)) {
                String baseVar = callBase.get(callSite);
                if(baseVar == null) throw new RuntimeException("Null base variable of virtual callsite: " + callSite);
                Variable baseVariable = varFactory.get(baseVar);
                callGraph.addVirtualCallSite(callSite, container, baseVariable, args, returnVar);
            } else if(specialCallSites.contains(callSite)) {
                String baseVar = callBase.get(callSite);
                if(baseVar == null) throw new RuntimeException("Null base variable of special callsite: " + callSite);
                Variable baseVariable = varFactory.get(baseVar);
                callGraph.addSpecialCallSite(callSite, container, baseVariable, args, returnVar);
            } else if(staticCallSites.contains(callSite)) {
                callGraph.addStaticCallSite(callSite, container, args, returnVar);
            } else {
                if (Options.isDebug)
                    System.err.println("Unknown callsite when buildCallee in PTA: " + callSite);
            }
        });

        db.query(Query.CALL_EDGE).forEachRemaining(list -> {
            String callsiteStr = list.get(0);
            Method caller = callGraph.getContainerOfInvokeSite(callsiteStr);
            if (caller != null) {
                Method callee = mtdFactory.get(list.get(1));
                caller.addToAttributeSet(CALLEE, callee);
                callee.addToAttributeSet(CALLER, caller);
                callGraph.addCallEdge(callsiteStr, callee);

                callGraph.addReachable(caller);
                callGraph.addReachable(callee);

                // Prepare information for this-assignment
                if (callee.isInstance()) {
                    InstanceMethod m = (InstanceMethod) callee;
                    Variable thisVar = m.getThis();
                    String baseVarStr = callBase.get(callsiteStr);
                    if (baseVarStr != null) {
                        Variable baseVar = varFactory.get(baseVarStr);
                        thisAssign.add(new Pair<>(baseVar, thisVar));
                    }
                }

            } else if (Global.isDebug()) {
                System.out.println("Null caller of: " + list.get(0));
            }
        });
        db.query(Query.Reachable).forEachRemaining(list -> {
            callGraph.addReachable(mtdFactory.get(list.get(0)));
        });

        db.query(Query.CALLEE_RECV_OBJ_CALLER).forEachRemaining(list -> {
            String calleeStr = list.get(0);
            String recvObjStr = list.get(1);
            String callerStr = list.get(2);
            Method callee = mtdFactory.get(calleeStr);
            Obj recvObj = objFactory.get(recvObjStr);
            Method caller = mtdFactory.get(callerStr);
            callGraph.addCalleeToCtxAndCaller(callee, recvObj, caller);
        });
    }

    public Iterator<Pair<Variable, Variable>> thisAssignItr() {
        return thisAssign.iterator();
    }

    public Set<Obj> allObjects() {
        return allObjs;
    }


    public Set<Method> reachableMethods() {
        return callGraph.getReachableMethods();
    }

    @SuppressWarnings("unchecked")
    public Set<Obj> pointsToSetOf(Variable var) {
        if (var.hasAttribute(PTS)) {
            return (Set<Obj>) var.getAttribute(PTS);
        } else { // in this case, the variable is a null pointer
            if (Global.isDebug()) {
                System.out.println(var + " is a null pointer.");
            }
            return Collections.emptySet();
        }
    }


    public long pointsToSetSizeOf(Variable var) {
        if (var.hasAttribute(PTS_SIZE)) {
            MutableLong size = (MutableLong) var.getAttribute(PTS_SIZE);
            return size.longValue();
        } else {
            return 0;
        }
    }


    public Set<Variable> variablesDeclaredIn(Method method) {
        return method.getAttributeSet(VARS_IN);
    }


    public Set<Obj> objectsAllocatedIn(Method method) {
        return method.getAttributeSet(ALLOCATED);
    }


    public Set<Method> calleesOf(Method method) {
        return method.getAttributeSet(CALLEE);
    }


    public Set<Method> callersOf(Method method) {
        return method.getAttributeSet(CALLER);
    }


    public Set<Method> methodsInvokedOn(Obj obj) {
        return obj.getAttributeSet(MTD_INVOKED);
    }


    public Set<Obj> receiverObjectsOf(Method method) {
        return method.getAttributeSet(RECEIVER);
    }


    public Type declaringAllocationTypeOf(Obj obj) {
        return (Type) obj.getAttribute(DECLARING_ALLOC_TYPE);
    }


    public Type declaringTypeOf(Method method) {
        return (Type) method.getAttribute(DECLARING_TYPE);
    }

    private void buildVarType(){
        db.query(Query.VAR_TYPE).forEachRemaining(list -> {
            String varName = list.get(0);
            String typeName = list.get(1);
            Variable var = varFactory.get(varName);
            Type type = typeFactory.get(typeName);
            var.setAttribute(DECLARING_TYPE, type);
        });
    }

    public Type typeOf(Variable var){
        return (Type) var.getAttribute(DECLARING_TYPE);
    }

    public Type typeOf(Field field){
        return ((DoopRichField) field).getType();
    }

    public Type declaringTypeOf(Field field){
        return ((DoopRichField) field).getDeclaringClassType();
    }

    public boolean notArrayIndex(Field field) {
        return field != arrayIndex;
    }


    /**
     * Build points-to sets of variables and static fields (instance field points to are in FieldPointsToGraph).
     */
    private void buildVarAndStaticFieldPointsToSet(VariableFactory varFactory, ObjFactory objFactory) {
        allObjs = new HashSet<>();
        db.query(Query.Stats_Simple_InsensVarPointsTo).forEachRemaining(list -> {
            String objName = list.get(0);
            String varName = list.get(1);
            Obj obj = objFactory.get(objName);
            Variable var = varFactory.get(varName);

            var.addToAttributeSet(PTS, obj);

            increasePointsToSetSizeOf(var);
            allObjs.add(obj);
        });

        db.query(Query.Insens_StaticFieldPointsTo).forEachRemaining(list -> {
            String objName = list.get(0);
            String fieldName = list.get(1);
            Obj objPointedBy = objFactory.get(objName);
            Field staticField = fieldFactory.get(fieldName);

            staticField.addToAttributeSet(PTS, objPointedBy);
            allObjs.add(objPointedBy);
        });
    }

    public Set<Obj> pointsToSetOf(Field staticField) {
        if (staticField.hasAttribute(PTS)) {
            return staticField.getAttributeSet(PTS);
        } else {
            return Collections.emptySet();
        }
    }




    private void increasePointsToSetSizeOf(Variable var) {
        if (var.hasAttribute(PTS_SIZE)) {
            MutableLong size = (MutableLong) var.getAttribute(PTS_SIZE);
            size.increase();
        } else {
            var.setAttribute(PTS_SIZE, new MutableLong(1));
        }
    }

    private void computeAllocatedObjects(ObjFactory objFactory, MethodFactory mtdFactory) {
        db.query(Query.OBJECT_IN).forEachRemaining(list -> {
            String objName = list.get(0);
            if (isNormalObject(objName)) {
                Obj obj = objFactory.get(objName);
                Method method = mtdFactory.get(list.get(1));
                method.addToAttributeSet(ALLOCATED, obj);
                obj.setAttribute(MTD_ON, method);
                allObjs.add(obj);
            }
        });
    }

    private boolean isNormalObject(String objName) {
        return !specialObjects.contains(objName) &&
                !objName.startsWith("<class "); // class constant
    }



    /**
     * Map each object to the methods invoked on it.
     */
    private void buildMethodsInvokedOnObjects(MethodFactory mtdFactory) {
        mtdFactory.getAllElements()
                .stream()
                .filter(Method::isInstance)
                .map(m -> (InstanceMethod) m)
                .forEach(instMtd -> {
                    Variable thisVar = instMtd.getThis();
                    if (pointsToSetOf(thisVar).isEmpty()) {
                        if (Options.isDebug)
                            System.err.println("ERROR_- EMPTY RECEIVER this: " + thisVar);
                    }
                    pointsToSetOf(thisVar).forEach(obj -> {
                        obj.addToAttributeSet(MTD_INVOKED, instMtd);
                    });
                });
    }

    /**
     * Map each object to the type which contains its allocation site.
     */
    private void buildDeclaringAllocationType(ObjFactory objFactory, TypeFactory typeFactory) {
        db.query(Query.DECLARING_CLASS_ALLOCATION).forEachRemaining(list -> {
            Obj obj = objFactory.get(list.get(0));
            Type type = typeFactory.get(list.get(1));
            obj.setAttribute(DECLARING_ALLOC_TYPE, type);
        });
    }

    /**
     * Map each instance method to their receiver objects.
     */
    private void buildReceiverObjects() {
        for (Obj obj : allObjects()) {
            for (Method method : methodsInvokedOn(obj)) {
                method.addToAttributeSet(RECEIVER, obj);
            }
        }
    }

    /**
     * Map each method to the variables declared in the method.
     */
    private void buildDeclaredVariables(MethodFactory mtdFactory, VariableFactory varFactory) {
        db.query(Query.VAR_IN).forEachRemaining(list -> {
            Variable var = varFactory.get(list.get(0));
            Method inMethod = mtdFactory.get(list.get(1));
            inMethod.addToAttributeSet(VARS_IN, var);
            var.setAttribute(MTD_ON, inMethod);
        });
    }

    public Method methodOf(Variable variable){
        return (Method) variable.getAttribute(MTD_ON);
    }

    public Method methodOf(Obj obj){
        return (Method) obj.getAttribute(MTD_ON);
    }
    /**
     * Map each method to the type which declares it.
     */
    private void buildDeclaringType(MethodFactory mtdFactory,
                                    TypeFactory typeFactory) {
        mtdFactory.getAllElements().forEach(m -> {
            String sig = m.toString();
            String typeName = sig.substring(1, sig.indexOf(':'));
            Type type = typeFactory.get(typeName);
            m.setAttribute(DECLARING_TYPE, type);
        });
    }

    private void buildMethodNeighborsMap(MethodFactory mtdFactory) {
        methodNeighborMap = new HashMap<>();

        db.query(Query.Method_Neighbor).forEachRemaining(list -> {
            Method method = mtdFactory.get(list.get(0));
            Method neighbor = mtdFactory.get(list.get(1));
            fillNeighborMap(method, neighbor, methodNeighborMap.get(method));

            fillNeighborMap(neighbor, method, methodNeighborMap.get(neighbor));

        });
        System.out.println("Method neighbors map total size: " + methodNeighborMap.keySet().size());
    }

    private void fillNeighborMap(Method method, Method neighbor, Set<Method> methods) {
        if (methodNeighborMap.containsKey(method)) {
            methods.add(neighbor);
        } else {
            Set<Method> neighborSet = new HashSet<>();
            neighborSet.add(neighbor);
            methodNeighborMap.put(method, neighborSet);
        }
    }

    private void buildMethodTotalVPTMap(MethodFactory mtdFactory) {
        methodIdMap = HashBiMap.create();
        methodTotalVPTMap = new HashMap<>();
        AtomicInteger id = new AtomicInteger(0);

        db.query(Query.Method_TotalVPT).forEachRemaining(list -> {
            Method method = mtdFactory.get(list.get(0));
            methodIdMap.put(method, id.getAndAdd(1));
            Integer totalVPT = Integer.parseInt(list.get(1));
            methodTotalVPTMap.put(method, totalVPT);
        });
    }


    public BiMap<Method, Integer> getMethodIdMap() {
        return methodIdMap;
    }

}