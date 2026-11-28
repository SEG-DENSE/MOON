package qilin.pta.toolkits.moon;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pascal.taie.collection.MultiMap;
import pascal.taie.collection.TwoKeyMultiMap;
import pascal.taie.util.Timer;
import qilin.core.PTA;
import qilin.core.pag.AllocNode;

import qilin.pta.toolkits.moon.ObjCollection.PartialCtxCollector;
import qilin.pta.toolkits.moon.ObjCollection.ObjCollector;
import qilin.pta.toolkits.moon.Traversal.Obj.TraversalInitializer;
import qilin.pta.toolkits.moon.Traversal.VFGTravForObj;
import qilin.pta.toolkits.moon.Support.MoonDataConstructor;
import qilin.stat.SimplifiedEvaluator;
import soot.ArrayType;

import java.util.Set;

public class Moon {
    private static final Logger logger = LoggerFactory.getLogger(Moon.class);
    public static boolean enableRecursivePRObjs = true;
    public static boolean enableMoonLight = false;

    private final PTA pta;
    private final int maxMatchLayer;
    public Moon(PTA pta, int maxMatchLayer){
        this.pta = pta;
        this.maxMatchLayer = maxMatchLayer;
    }

    public MoonResult analyze() {
        System.out.println("Moon starts with object context limit = " + maxMatchLayer);
        MoonDataConstructor.MoonDataStructure moonData = Timer.runAndCount(() -> new MoonDataConstructor(pta).analyze(), "#Moon Data Construction");

        TraversalInitializer traversalInitializer = new TraversalInitializer(moonData, maxMatchLayer);
        var objToBaseVar = traversalInitializer.initializeObjToVarMap();
        VFGTravForObj traversal = new VFGTravForObj(maxMatchLayer, moonData);
        var traversalRet = traversal.traverse(objToBaseVar);

        ObjCollector objCollector = new ObjCollector(maxMatchLayer, moonData);
        var collectionDetails = objCollector.analyze(traversalRet);
        if(!enableMoonLight){
            return new MoonResult(collectionDetails.prObjs());
        }

        PartialCtxCollector ctxCollector = new PartialCtxCollector(moonData, collectionDetails, maxMatchLayer);
        var partialPRObjToCtx = Timer.runAndCount(ctxCollector::analyze, "#Partial Ctx Collection");
        logger.info("#Total Precision-Relevant Contexts: {}", partialPRObjToCtx.size());
        return new MoonResult(partialPRObjToCtx);
    }



    public static class MoonResult{
        private TwoKeyMultiMap<Object, Object, Object> objToCtxs;
        private Set<AllocNode> objs;
        public MoonResult(TwoKeyMultiMap<Object, Object, Object> objToCtxs){
            this.objToCtxs = objToCtxs;
        }

        public MoonResult(Set<AllocNode> objs){
            this.objs = objs;
        }

        public TwoKeyMultiMap<Object, Object, Object> getObjToCtxs() {
            return objToCtxs;
        }

        public Set<AllocNode> getObjs() {
            return objs;
        }
    }
}
