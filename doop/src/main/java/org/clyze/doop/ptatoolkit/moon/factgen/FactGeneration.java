package org.clyze.doop.ptatoolkit.moon.factgen;

import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.util.collection.multimap.MultiHashMap;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.PrintWriter;
import java.util.Objects;

public class FactGeneration {
    private final static Logger logger = LoggerFactory.getLogger(FactGeneration.class);
    private enum FactType {
        CONTAINER_OBJ,
        PARTIAL,
        DIST_OBJ,
        DIST_CTX,
        REMOVED_CTX
    }

    private final MultiMap<FactType, Fact> facts = new MultiHashMap<>();
    public void recordContainerObj(Obj obj) {
        facts.put(FactType.CONTAINER_OBJ, new ObjFact(obj));
    }

    public void recordPartial(Obj obj) {
        facts.put(FactType.PARTIAL, new ObjFact(obj));
    }

    public void recordDistObj(Obj obj) {
        facts.put(FactType.DIST_OBJ, new ObjFact(obj));
    }

    public void recordDistCtx(Obj obj) {
        facts.put(FactType.DIST_CTX, new ObjFact(obj));
    }

    public void recordRemovedCtx(Obj obj, Obj ctxObj) {
        facts.put(FactType.REMOVED_CTX, new ObjCtxFact(obj ,ctxObj));
    }


    public void generateFacts(File outputPath){
        for (FactType factType : facts.keySet()) {
            File factFile = new File(outputPath, factType.toString() + ".facts");
            PrintWriter writer = null;
            try {
                writer = new PrintWriter(factFile);
                for (Fact fact : facts.get(factType)) {
                    writer.println(fact.toString());
                }
                writer.flush();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (writer != null) {
                    writer.close();
                }
            }
        }

        logger.info("Generated facts at: {}", outputPath.getAbsolutePath());
    }

    private interface Fact {
    }

    private static class ObjFact implements Fact {
        Obj obj;

        ObjFact(Obj obj) {
            this.obj = obj;
        }

        @Override
        public int hashCode() {
            return obj.hashCode();
        }

        @Override
        public boolean equals(Object obj) {
            if (obj instanceof ObjFact) {
                return this.obj.equals(((ObjFact) obj).obj);
            }
            return false;
        }

        @Override
        public String toString() {
            return obj.toString();
        }
    }

    private static class ObjCtxFact implements Fact {
        Obj obj;
        Obj ctxObj;
        ObjCtxFact(Obj obj, Obj ctxObj) {
            this.obj = obj;
            this.ctxObj = ctxObj;
        }
        @Override
        public int hashCode() {
            return Objects.hash(obj, ctxObj);
        }

        @Override
        public boolean equals(Object o) {
            if  (o instanceof ObjCtxFact) {
                ObjCtxFact other =  (ObjCtxFact) o;
                return Objects.equals(obj, other.obj) && Objects.equals(ctxObj, other.ctxObj);
            }
            return false;
        }

        @Override
        public String toString() {
            return obj + "\t" + ctxObj;
        }
    }
}
