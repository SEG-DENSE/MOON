package qilin.util.collect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class UnionFind<T> {

    private final Map<T, T> parent = new HashMap<>(); // child -> parent
    private final Map<T, Integer> rank = new HashMap<>();

    public T find(T x) {
        parent.putIfAbsent(x, x);
        rank.putIfAbsent(x, 0);

        if (!parent.get(x).equals(x)) {
            parent.put(x, find(parent.get(x))); // path compression
        }
        return parent.get(x);
    }

    public void union(T a, T b) {
        T rootA = find(a);
        T rootB = find(b);

        if (rootA.equals(rootB)) return;

        int rankA = rank.get(rootA);
        int rankB = rank.get(rootB);

        if (rankA < rankB) {
            parent.put(rootA, rootB);
        } else if (rankA > rankB) {
            parent.put(rootB, rootA);
        } else {
            parent.put(rootB, rootA);
            rank.put(rootA, rankA + 1);
        }
    }
    public Map<T, Set<T>> getDisjointSets() {
        Map<T, Set<T>> result = new HashMap<>();

        for (T x : parent.keySet()) {
            T root = find(x);
            result.computeIfAbsent(root, k -> new HashSet<>()).add(x);
        }

        return result;
    }
}
