package org.clyze.doop.ptatoolkit.moon.doop.type;

import org.clyze.doop.ptatoolkit.doop.basic.DoopType;

public class DoopClassType extends DoopType {

    private final boolean isAbstract;
    private final String shortName;
    public DoopClassType(String typeName, int id, boolean isAbstract) {
        super(typeName, id);
        if (typeName.lastIndexOf(".") == -1) {
            this.shortName = typeName;
        } else {
            this.shortName = typeName.substring(typeName.lastIndexOf(".") + 1);
        }
        this.isAbstract = isAbstract;
    }

    public boolean isAbstract() {
        return isAbstract;
    }

    public String getShortName() {
        return shortName;
    }
}
