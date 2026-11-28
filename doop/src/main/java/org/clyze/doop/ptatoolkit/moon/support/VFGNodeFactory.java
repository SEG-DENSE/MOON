package org.clyze.doop.ptatoolkit.moon.support;

import org.clyze.doop.ptatoolkit.moon.graph.*;
import org.clyze.doop.ptatoolkit.pta.basic.Field;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;
import org.clyze.doop.util.collection.twokeymap.TwoKeyHashMap;
import org.clyze.doop.util.collection.twokeymap.TwoKeyMap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class VFGNodeFactory {
    private final Set<VFGNode> vfgNodes = new HashSet<>();
    private final Map<Variable, VFGVarNode> var2node = new HashMap<>();
    private final TwoKeyMap<Obj, Field, VFGInstanceFieldNode> instanceField2node = new TwoKeyHashMap<>();
    private final Map<Field, VFGStaticFieldNode> staticField2node = new HashMap<>();
    private final Map<Obj, VFGObjNode> obj2node = new HashMap<>();

    public VFGObjNode getObjNode(Obj obj) {
        if (!obj2node.containsKey(obj)) {
            VFGObjNode node = new VFGObjNode(obj);
            obj2node.put(obj, node);
            vfgNodes.add(node);
            return node;
        }
        return obj2node.get(obj);
    }

    public VFGStaticFieldNode getStaticFieldNode(Field field) {
        if (!staticField2node.containsKey(field)) {
            VFGStaticFieldNode node = new VFGStaticFieldNode(field);
            staticField2node.put(field, node);
            vfgNodes.add(node);
            return node;
        }
        return staticField2node.get(field);
    }

    public VFGVarNode getVarNode(Variable var) {
        if (!var2node.containsKey(var)) {
            VFGVarNode node = new VFGVarNode(var);
            var2node.put(var, node);
            vfgNodes.add(node);
            return node;
        }
        return var2node.get(var);
    }

    public VFGInstanceFieldNode getInstanceFieldNode(Obj base, Field field) {
        if (!instanceField2node.containsKey(base, field)) {
            VFGInstanceFieldNode node = new VFGInstanceFieldNode(base, field);
            instanceField2node.put(base, field, node);
            vfgNodes.add(node);
            return node;
        }
        return instanceField2node.get(base, field);
    }
}
