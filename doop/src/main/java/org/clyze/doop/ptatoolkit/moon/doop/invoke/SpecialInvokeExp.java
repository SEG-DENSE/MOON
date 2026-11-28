package org.clyze.doop.ptatoolkit.moon.doop.invoke;

import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Map;
import java.util.Objects;

public class SpecialInvokeExp extends InstanceCallSite {

    public SpecialInvokeExp(String callSite, Variable base, Map<Integer, Variable> args,
                            Variable returnVar) {
        super(base, callSite, args, returnVar);
    }


    @Override
    public int hashCode() {
        return Objects.hash(base, callSite, args, resultVar);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        SpecialInvokeExp other = (SpecialInvokeExp) obj;
        return Objects.equals(base, other.base) && Objects.equals(callSite, other.callSite)
                && Objects.equals(args, other.args) && Objects.equals(resultVar, other.resultVar);
    }

    @Override
    public String toString() {
        return "SpecialCallSite{" +
                "base=" + base +
                ", callSite='" + callSite + '\'' +
                '}';
    }
}
