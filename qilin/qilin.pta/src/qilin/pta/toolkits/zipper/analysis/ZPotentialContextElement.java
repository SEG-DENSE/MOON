package qilin.pta.toolkits.zipper.analysis;

import pascal.taie.collection.Maps;
import pascal.taie.collection.MultiMap;
import pascal.taie.collection.Sets;
import qilin.core.PTA;
import qilin.core.builder.MethodCallDetail;
import qilin.core.pag.AllocNode;
import qilin.core.pag.LocalVarNode;
import qilin.core.pag.VirtualCallSite;
import qilin.pta.toolkits.zipper.flowgraph.ObjectAllocationGraph;
import qilin.util.PTAUtils;
import qilin.util.collect.SetFactory;
import soot.ArrayType;
import soot.SootMethod;
import soot.Type;
import soot.jimple.InstanceInvokeExpr;
import soot.jimple.InvokeExpr;
import soot.jimple.Stmt;
import soot.jimple.toolkits.callgraph.CallGraph;
import soot.jimple.toolkits.callgraph.Edge;
import soot.util.NumberedString;
import soot.util.queue.QueueReader;

import java.util.HashSet;
import java.util.Set;

public class ZPotentialContextElement {


    private final MultiMap<Type, SootMethod> type2PCEMethods = Maps.newConcurrentMultiMap();
    private final PTA pta;
    private final MultiMap<AllocNode, SootMethod> objToInvokedMethods;
    public ZPotentialContextElement(PTA prePTA, ObjectAllocationGraph oag) {
        this.pta = prePTA;
        objToInvokedMethods = buildObjAndInvokeToCallee();

        SetFactory<SootMethod> canonicalizer = new SetFactory<>();
        MultiMap<Type, AllocNode> type2Objs = oag.getType2Objs();


        type2Objs.keySet().parallelStream().forEach(
                type -> {
                    Set<AllocNode> objs = type2Objs.get(type);
                    Set<SootMethod> methods = Sets.newSet();
                    for (AllocNode obj : objs) {
                        Set<SootMethod> invokedMethods = objToInvokedMethods.get(obj);
                        if (invokedMethods != null) {
                            methods.addAll(invokedMethods);
                        }
                    }

                    for (AllocNode allocatee : oag.getAllocateesOf(type)) {
                        Set<SootMethod> invokedMethods = objToInvokedMethods.get(allocatee);
                        if (invokedMethods != null) {
                            methods.addAll(invokedMethods);
                        }
                    }
                    type2PCEMethods.putAll(type, canonicalizer.get(methods));
                }
        );


    }


    private MultiMap<AllocNode, SootMethod> buildObjAndInvokeToCallee(){
        MultiMap<AllocNode, SootMethod> objToInvokedMethods = Maps.newConcurrentMultiMap();
        var pag = pta.getPag();
        MethodCallDetail methodCallDetail = MethodCallDetail.v();
        CallGraph callgraph = pta.getCallGraph();
        // collect virtual callsites.
        Set<VirtualCallSite> vcallsites = new HashSet<>();
        for (Edge edge : callgraph) {
            SootMethod tgtM = edge.tgt();
            if (tgtM.isStatic() || tgtM.isPhantom()) {
                continue;
            }
            final Stmt s = edge.srcStmt();
            InvokeExpr ie = s.getInvokeExpr();
            if (ie instanceof InstanceInvokeExpr iie) {
                LocalVarNode receiver = pag.findLocalVarNode(iie.getBase());
                NumberedString subSig = iie.getMethodRef().getSubSignature();
                VirtualCallSite virtualCallSite = new VirtualCallSite(receiver, s, edge.src(), iie, subSig, soot.jimple.toolkits.callgraph.Edge.ieToKind(iie));
                vcallsites.add(virtualCallSite);
            } else {
                throw new RuntimeException("ie could not be of " + ie.getClass());
            }
        }
        vcallsites.parallelStream().forEach(vcallsite -> {
            // foreach virtualcallsite, we build mapping from their receiver objects.
            InstanceInvokeExpr iie = vcallsite.iie();
            LocalVarNode receiver = pag.findLocalVarNode(iie.getBase());
            for (AllocNode heap : pta.reachingObjects(receiver).toCIPointsToSet().toCollection()) {
                if(heap.getType() instanceof ArrayType) continue;
                QueueReader<SootMethod> reader = PTAUtils.dispatch(heap.getType(), vcallsite);
                while (reader.hasNext()) {
                    SootMethod tgtM = reader.next();
                    if(tgtM.isStatic()){
                        throw new RuntimeException("Should not be static.");
                    }
                    objToInvokedMethods.put(heap, tgtM);
                    for (SootMethod staticCallee : methodCallDetail.bfsReachable(tgtM, false, true)) {
                        objToInvokedMethods.put(heap, staticCallee);
                    }
                }
            }
        });

        return objToInvokedMethods;
    }

    public Set<SootMethod> PCEMethodsOf(final Type type) {
        return this.type2PCEMethods.get(type);
    }

    public Set<SootMethod> methodsInvokedOn(final AllocNode obj) {
        return this.objToInvokedMethods.get(obj);
    }
}
