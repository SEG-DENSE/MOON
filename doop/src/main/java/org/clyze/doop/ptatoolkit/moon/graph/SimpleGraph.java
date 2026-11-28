package org.clyze.doop.ptatoolkit.moon.graph;

import org.clyze.doop.ptatoolkit.util.graph.DirectedGraph;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;

import java.util.*;

public class SimpleGraph<N> implements DirectedGraph<N> {
    private final Set<N> nodes = new HashSet<>();

    private final MultiMap<N, N> preds = new MultiHashMap<>();

    private final MultiMap<N, N> succs = new MultiHashMap<>();


    public void addNode(N node) {
        nodes.add(node);
    }

    public void addEdge(N source, N target) {
        nodes.add(source);
        nodes.add(target);
        preds.put(target, source);
        succs.put(source, target);
    }

    /**
     * Removes a node from this graph.
     * All edges from/to the node will also be removed.
     */
    public void removeNode(N node) {
        nodes.remove(node);
        preds.remove(node);
        succs.remove(node);
    }

    /**
     * Removes an edge from this graph.
     */
    public void removeEdge(N source, N target) {
        throw new RuntimeException("Not implemented yet");
//        preds.remove(target, source);
//        succs.remove(source, target);
    }


    @Override
    public Set<N> allNodes() {
        return Collections.unmodifiableSet(nodes);
    }

    @Override
    public Set<N> predsOf(N n) {
        return preds.get(n);
    }

    @Override
    public Set<N> succsOf(N n) {
        return succs.get(n);
    }
}
