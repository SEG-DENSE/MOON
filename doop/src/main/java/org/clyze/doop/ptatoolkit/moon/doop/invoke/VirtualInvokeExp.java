package org.clyze.doop.ptatoolkit.moon.doop.invoke;

import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Map;
import java.util.Objects;

public class VirtualInvokeExp extends InstanceCallSite {


    public VirtualInvokeExp(String callSite, Variable base, Map<Integer, Variable> args,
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
        VirtualInvokeExp other = (VirtualInvokeExp) obj;
        return Objects.equals(base, other.base) && Objects.equals(callSite, other.callSite)
                && Objects.equals(args, other.args)
                && Objects.equals(resultVar, other.resultVar);
    }

    @Override
    public String toString() {
        return "VirtualCallSite{" +
                "base=" + base +
                ", callSite='" + callSite + '\'' +
                '}';
    }
}
