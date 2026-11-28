package org.clyze.doop.ptatoolkit.moon.doop.invoke;

import org.clyze.doop.ptatoolkit.moon.doop.CallSite;
import org.clyze.doop.ptatoolkit.pta.basic.Variable;

import java.util.Map;

public abstract class InstanceCallSite extends CallSite {
    protected final Variable base;

    public InstanceCallSite(Variable base, String callSite, Map<Integer, Variable> args,
                            Variable returnVar) {
        super(callSite, args, returnVar);
        this.base = base;
    }

    public Variable getBase() {
        return base;
    }
}
