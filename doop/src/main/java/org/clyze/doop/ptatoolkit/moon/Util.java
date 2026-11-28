package org.clyze.doop.ptatoolkit.moon;

import java.util.Collection;
import java.util.Set;

public class Util {


    public static <E> boolean haveOverlap(Collection<E> s1, Collection<E> s2) {

        Set<E> small, large;
        if (s1.size() <= s2.size()) {
            small = (Set<E>) s1;
            large = (Set<E>)s2;
        } else {
            small = (Set<E>)s2;
            large = (Set<E>)s1;
        }
        for (E o : small) {
            if (large.contains(o)) {
                return true;
            }
        }
        return false;
    }
}
