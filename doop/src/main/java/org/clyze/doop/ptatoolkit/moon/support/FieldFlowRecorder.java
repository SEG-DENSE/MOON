package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.doop.basic.DoopInstanceMethod;
import org.clyze.doop.ptatoolkit.moon.Util;
import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.type.TypeSystem;
import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.pta.basic.*;
import org.clyze.doop.ptatoolkit.util.Pair;
import org.clyze.doop.util.collection.multimap.ConcurrentMultiMap;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.clyze.doop.util.collection.twokeymultimap.ConcurrentTwoKeyMultiMap;
import org.clyze.doop.util.collection.twokeymultimap.TwoKeyMultiMap;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class FieldFlowRecorder {


    protected final MultiMap<Field, VFGVarNode> fieldToInParams = new ConcurrentMultiMap<>();
    protected final MultiMap<Field, VFGVarNode> fieldToOutParams = new ConcurrentMultiMap<>();


    protected final TwoKeyMultiMap<Obj, Field, VFGVarNode> objToNonThisFieldStore = new ConcurrentTwoKeyMultiMap<>();
    protected final TwoKeyMultiMap<Obj, Field, VFGVarNode> objToNonThisFieldLoad = new ConcurrentTwoKeyMultiMap<>();
    protected final Set<Field> hasNonThisFieldLoad = ConcurrentHashMap.newKeySet();
    protected final MultiMap<Obj, VFGVarNode> objToArgOfInvokeMethods = new ConcurrentMultiMap<>();
    private final FieldRecorder fieldRecorder;
    private final VFG VFGForHeap;
    private final DoopPointsToAnalysisForMoon pta;
    private final MultiMap<Obj, Method> objToInvokeMethods;
    private final VFGNodeFactory vfgNodeFactory;
    private final boolean isBenTooLarge;
    private Set<Field> trimFields = Collections.emptySet();
    public FieldFlowRecorder(DoopPointsToAnalysisForMoon pta, FieldRecorder fieldRecorder,
                             VFG VFGForHeap, MultiMap<Obj, Method> objToInvokeMethods,
                             VFGNodeFactory vfgNodeFactory, boolean isBenTooLarge) {
        this.pta = pta;
        this.fieldRecorder = fieldRecorder;
        this.VFGForHeap = VFGForHeap;
        this.objToInvokeMethods = objToInvokeMethods;
        this.vfgNodeFactory = vfgNodeFactory;
        this.isBenTooLarge = isBenTooLarge;
    }

    public static <T> List<T> take(Set<T> set, int k) {
        List<T> result = new ArrayList<>(Math.min(k, set.size()));

        int count = 0;
        for (T elem : set) {
            if (count++ == k) break;
            result.add(elem);
        }

        return result;
    }

    public void build(KeyTypeCollector openTypeCollector) {
        Set<Field> allFields = fieldRecorder.allFields(openTypeCollector);

        if (isBenTooLarge) {
            int limit = 1000;
            trimFields = new HashSet<>(take(allFields, limit));
            System.err.println("Warning: only build for " + limit + " fields");
            allFields = trimFields;
        }
        allFields.parallelStream()
                .forEach(field -> {
                    boolean needInCheck = false;
                    Set<VFGVarNode> retOrParams = traversal(field, false);
                    if (!retOrParams.isEmpty()) {
                        needInCheck = true;
                        fieldToOutParams.putAll(field, retOrParams);
                    }
                    needInCheck |= hasNonThisFieldLoad.contains(field);
                    if (needInCheck) {
                        Set<VFGVarNode> paramsOrThis = traversal(field, true);
                        if (!paramsOrThis.isEmpty()) {
                            fieldToInParams.putAll(field, paramsOrThis);
                        }
                    }
                });

        objToInvokeMethods.keySet().parallelStream().forEach(obj -> {
            Set<Method> invokeMethods = objToInvokeMethods.get(obj);
            invokeMethods.forEach(m -> {
                for (Variable parameter : m.getParameters()) {
                    Type paramType = pta.typeOf(parameter);
                    if (TypeSystem.isConcernedType(paramType)) {
                        objToArgOfInvokeMethods.put(obj, vfgNodeFactory.getVarNode(parameter));
                    }
                }
                if (m instanceof DoopInstanceMethod) {
                    DoopInstanceMethod instanceMethod = (DoopInstanceMethod) m;
                    objToArgOfInvokeMethods.put(obj, vfgNodeFactory.getVarNode(instanceMethod.getThis()));
                }
            });
        });


    }


    private boolean hasInflow(Obj heap, Field field) {
        if (objToNonThisFieldStore.containsKey(heap, field)) return true;
        return Util.haveOverlap(fieldToInParams.get(field), objToArgOfInvokeMethods.get(heap));
    }

    private boolean hasOutflow(Obj heap, Field field) {
        if (objToNonThisFieldLoad.containsKey(heap, field)) return true;
        Set<Method> invokedMethods = objToInvokeMethods.get(heap);
        return fieldToOutParams.get(field).stream()
                .anyMatch(v -> invokedMethods.contains(pta.methodOf(v.getVar())));
    }

    public boolean isConnceredField(Obj heap, Field field) {
        if (isBenTooLarge && !trimFields.contains(field)) return true;
        return hasInflow(heap, field) && hasOutflow(heap, field);
    }

    private Set<VFGVarNode> traversal(Field field, boolean isInflow) {
        Set<VFGVarNode> ret = new HashSet<>();
        MultiMap<Traversal, VFGNode> state2nodes = new MultiHashMap<>();
        Stack<Pair<VFGNode, Traversal>> stack = new Stack<>();

        Set<Method> inMethods = fieldRecorder.fieldToBaseObjs.get(field).stream()
                .map(objToInvokeMethods::get).flatMap(Set::stream).collect(Collectors.toSet());

        VFGForHeap.getThisVars().stream().filter(thisVar -> {
            Method method = pta.methodOf(thisVar);
            return inMethods.contains(method);
        }).forEach(thisVar -> stack.push(Pair.of(vfgNodeFactory.getVarNode(thisVar), Traversal.ThisAlias)));

        while (!stack.isEmpty()) {
            Pair<VFGNode, Traversal> front = stack.pop();
            if (front.getSecond() == Traversal.Finish) {
                if (front.getFirst() instanceof VFGVarNode) {
                    VFGVarNode v = (VFGVarNode) front.getFirst();
                    ret.add(v);
                }
            }
            state2nodes.put(front.getSecond(), front.getFirst());
            Set<Pair<VFGNode, Traversal>> nexts = move(front, field, isInflow);
            for (Pair<VFGNode, Traversal> nodeState : nexts) {
                if (!state2nodes.get(nodeState.getSecond()).contains(nodeState.getFirst())) {
                    stack.add(nodeState);
                }
            }
        }
        return ret;
    }


    private Set<Pair<VFGNode, Traversal>> move(Pair<VFGNode, Traversal> nodeState, Field field, boolean in) {
        VFGNode node = nodeState.getFirst();
        Traversal state = nodeState.getSecond();
        Set<Pair<VFGNode, Traversal>> ret = new HashSet<>();

        for (VFGEdge outEdge : VFGForHeap.getSuccsOf(node)) {
            boolean metTargetField = false;
            if (outEdge instanceof VFGFieldEdge) {
                VFGFieldEdge fieldEdge = (VFGFieldEdge) outEdge;
                metTargetField = fieldEdge.field().equals(field);
            }

            Traversal next;
            if (in) {
                next = moveForIn(state, outEdge.kind(), metTargetField, true);
            } else {
                next = moveForOut(state, outEdge.kind(), metTargetField, true);
            }

            if (next != Traversal.Undef) {
                ret.add(Pair.of(outEdge.tgt(), next));
            }

        }

        for (VFGEdge inEdge : VFGForHeap.getPredsOf(node)) {

            boolean metTargetField = false;
            if (inEdge instanceof VFGFieldEdge) {
                VFGFieldEdge fieldEdge = (VFGFieldEdge) inEdge;
                metTargetField = fieldEdge.field().equals(field);
            }
            Traversal nextState;
            if (in) {
                nextState = moveForIn(state, inEdge.kind(), metTargetField, false);
            } else {
                nextState = moveForOut(state, inEdge.kind(), metTargetField, false);
            }
            if (nextState != Traversal.Undef) {
                ret.add(Pair.of(inEdge.src(), nextState));
            }

        }

        return ret;
    }

    private Traversal moveForOut(Traversal currState, FlowKind kind, boolean fieldMatch, boolean isForward) {

        if (currState == Traversal.THIS) {
            if (!isForward && kind == FlowKind.THIS_CONNECT) {
                return Traversal.ThisAlias;
            }
        } else if (currState == Traversal.ThisAlias) {
            if (isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN) {
                    return Traversal.ThisAlias;
                } else if (kind == FlowKind.FIELD_LOAD) {
                    if (fieldMatch) {
                        return Traversal.DirectVar;
                    }
                }
            }
        } else if (currState == Traversal.DirectVar) {
            if (isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN || kind == FlowKind.FIELD_LOAD || kind == FlowKind.CALL_LOAD) {
                    return Traversal.DirectVar;
                } else if (kind == FlowKind.RETURN) {
                    return Traversal.Finish;
                } else if (kind == FlowKind.FIELD_STORE || kind == FlowKind.CALL_STORE) {
                    return Traversal.StoredInVar;
                }
            } else {
                if (kind == FlowKind.FIELD_STORE || kind == FlowKind.CALL_STORE) {
                    return Traversal.StoredInVar;
                }
            }
        } else if (currState == Traversal.StoredInVar) {
            if (!isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN || kind == FlowKind.FIELD_LOAD || kind == FlowKind.CALL_LOAD) {
                    return Traversal.StoredInVar;
                } else if (kind == FlowKind.NEW) {
                    return Traversal.Allocation;
                }
            } else {
                if (kind == FlowKind.PARAMETER_PASSING) {
                    return Traversal.Finish;
                }
            }
        } else if (currState == Traversal.Allocation) {
            if (isForward && kind == FlowKind.NEW) {
                return Traversal.DirectVar;
            }
        }

        return Traversal.Undef;
    }

    private Traversal moveForIn(Traversal currState, FlowKind kind, boolean fieldMatch, boolean isForward) {
        if (currState == Traversal.Allocation) {
            if (isForward && kind == FlowKind.NEW) {
                return Traversal.DirectVar;
            }
        } else if (currState == Traversal.THIS) {
            if (!isForward && kind == FlowKind.THIS_CONNECT) {
                return Traversal.ThisAlias;
            }
        } else if (currState == Traversal.DirectVar) {
            if (isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN || kind == FlowKind.FIELD_LOAD || kind == FlowKind.CALL_LOAD) {
                    return Traversal.DirectVar;
                } else if (kind == FlowKind.FIELD_STORE || kind == FlowKind.CALL_STORE) {
                    return Traversal.StoredInVar;
                }
            } else {
                if (kind == FlowKind.FIELD_STORE || kind == FlowKind.CALL_STORE) {
                    return Traversal.StoredInVar;
                }
            }
        } else if (currState == Traversal.StoredInVar) {

            if (!isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN || kind == FlowKind.FIELD_LOAD || kind == FlowKind.CALL_LOAD) {
                    return Traversal.StoredInVar;
                } else if (kind == FlowKind.NEW) {
                    return Traversal.Allocation;
                }
            } else {
                if (kind == FlowKind.PARAMETER_PASSING) {
                    return Traversal.Finish;
                }
            }
        } else if (currState == Traversal.ThisAlias) {

            if (isForward) {
                if (kind == FlowKind.LOCAL_ASSIGN) {
                    return Traversal.ThisAlias;
                } else if (kind == FlowKind.FIELD_LOAD) {
                    if (fieldMatch) {
                        return Traversal.DirectVar;
                    }
                }
            } else {
                if (kind == FlowKind.FIELD_STORE) {
                    if (fieldMatch) return Traversal.StoredInVar;
                }
            }
        }

        return Traversal.Undef;
    }


    private enum Traversal {
        DirectVar, StoredInVar, Allocation, ThisAlias, THIS, Finish, Undef
    }

}
