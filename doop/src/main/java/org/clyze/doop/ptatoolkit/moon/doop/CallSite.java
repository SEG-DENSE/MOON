package org.clyze.doop.ptatoolkit.moon.doop;

import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Map;
import java.util.Optional;

public abstract class CallSite {
    protected final String callSite;
    protected final Map<Integer, Variable> args;
    protected final Variable resultVar;
    public CallSite(String callSite, Map<Integer, Variable> args, Variable resultVar){
        this.callSite = callSite;
        this.args = args;
        this.resultVar = resultVar;
    }
    public String getCallSite() {
        return callSite;
    }

    public Map<Integer, Variable> getArgs() {
        return args;
    }

    public Optional<Variable> getResultVar() {
        return Optional.ofNullable(resultVar);
    }
}
