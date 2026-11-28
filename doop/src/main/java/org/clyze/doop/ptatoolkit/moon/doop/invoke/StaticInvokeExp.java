package org.clyze.doop.ptatoolkit.moon.doop.invoke;

import org.clyze.doop.ptatoolkit.moon.doop.CallSite;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Map;
import java.util.Objects;

public class StaticInvokeExp extends CallSite {

    public StaticInvokeExp(String callSite, Map<Integer, Variable> args, Variable returnVar){
        super(callSite, args, returnVar);
    }

    @Override
    public String toString() {
        return "StaticCallSite{" +
                "callSite='" + callSite + '\'' +
                '}';
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        StaticInvokeExp that = (StaticInvokeExp) obj;
        return callSite.equals(that.callSite) && args.equals(that.args)
                && Objects.equals(resultVar, that.resultVar);
    }

    @Override
    public int hashCode() {
        return Objects.hash(callSite, args, resultVar);
    }
}
