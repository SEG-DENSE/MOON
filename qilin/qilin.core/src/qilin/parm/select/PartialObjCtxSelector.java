package qilin.parm.select;

import pascal.taie.collection.Hashes;
import pascal.taie.collection.MultiMap;
import pascal.taie.collection.TwoKeyMultiMap;
import qilin.core.context.ContextElement;
import qilin.core.context.ContextElements;
import qilin.core.pag.AllocNode;
import qilin.core.pag.FieldValNode;
import qilin.core.pag.LocalVarNode;
import qilin.parm.ctxcons.CtxConstructor;
import soot.ArrayType;
import soot.Context;
import soot.SootMethod;

import java.util.Arrays;
import java.util.List;

public class PartialObjCtxSelector extends CtxSelector {

    private final TwoKeyMultiMap<Object, Object, Object> objExprToCtxs;

    public PartialObjCtxSelector(TwoKeyMultiMap<Object, Object, Object> objExprToCtxs) {
        this.objExprToCtxs = objExprToCtxs;
    }

    @Override
    public Context select(SootMethod m, Context context) {
        return context;
    }

    @Override
    public Context select(LocalVarNode lvn, Context context) {
        return context;
    }

    @Override
    public Context select(FieldValNode fvn, Context context) {
        return context;
    }

    @Override
    public Context select(AllocNode heap, Context context){
        final Object ir = heap.getNewExpr();
        if (!objExprToCtxs.containsKey(ir))
            return CtxConstructor.emptyContext;

        if (heap.getType() instanceof ArrayType)
            return context;

        final ContextElements ctxElems = (ContextElements) context;
        final ContextElement[] elmArr = ctxElems.getElements();
        final int len = elmArr.length;


        if (len == 0)
            return context;

        AllocNode objElm = (AllocNode) elmArr[0];
        Object expr = objElm.getNewExpr();
        if(objExprToCtxs.containsKey(ir, expr)){
            return context;
        }
        return CtxConstructor.emptyContext;

    }


}
