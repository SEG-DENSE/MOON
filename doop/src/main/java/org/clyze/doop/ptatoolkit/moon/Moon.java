package org.clyze.doop.ptatoolkit.moon;

import org.clyze.doop.ptatoolkit.moon.doop.DoopPointsToAnalysisForMoon;
import org.clyze.doop.ptatoolkit.moon.doop.type.DoopArrayType;
import org.clyze.doop.ptatoolkit.moon.factgen.FactGeneration;
import org.clyze.doop.ptatoolkit.moon.graph.VFGVarNode;
import org.clyze.doop.ptatoolkit.moon.objcollection.ObjCollector;
import org.clyze.doop.ptatoolkit.moon.objcollection.PartialCtxCollector;
import org.clyze.doop.ptatoolkit.moon.support.MoonDataConstructor;
import org.clyze.doop.ptatoolkit.moon.support.Timer;
import org.clyze.doop.ptatoolkit.moon.traversal.STraversalResult;
import org.clyze.doop.ptatoolkit.moon.traversal.TraversalInitializer;
import org.clyze.doop.ptatoolkit.moon.traversal.VFGTrav;
import org.clyze.doop.ptatoolkit.pta.basic.Obj;
import org.clyze.doop.util.collection.multimap.MultiMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.*;

public class Moon {
    private static final Logger logger = LoggerFactory.getLogger(Moon.class);
    public static boolean enableRecursivePRObjs = true;
    public static boolean enableMoonLight = false;

    public static void main(String[] args) throws IOException {
        Options opt = Options.parse(args);
        Timer.runAndCount(() -> run(opt), "Running Moon");
    }

    public static void run(Options option) {
        File outDir = new File(option.getOutPath());
        if (!outDir.exists()) {
            try {
                Files.createDirectories(outDir.toPath());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        File outputFile = new File(option.getOutPath(), option.getOutputFile());


        String dbPath = option.getDbPath();
        int maxMatchLayer = option.getMaxMatchLayer();
        enableMoonLight = option.isLight();
        logger.info("{} starts with object context: {}", enableMoonLight ? "MoonLight" : "Moon", maxMatchLayer);
        DoopPointsToAnalysisForMoon pta = Timer.runAndCount(
                () -> new DoopPointsToAnalysisForMoon(dbPath), "Loading Doop Points-to Analysis"
        );

        MoonDataConstructor.MoonDataStructure moonData = Timer.runAndCount(
                () -> new MoonDataConstructor(pta).analyze(), "#Moon Data Construction");

        TraversalInitializer traversalInitializer = new TraversalInitializer(moonData, maxMatchLayer);
        MultiMap<Obj, VFGVarNode> objToBaseVar = traversalInitializer.initializeObjToVarMap();
        VFGTrav traversal = new VFGTrav(maxMatchLayer, moonData);
        List<MultiMap<Obj, STraversalResult>> traversalRet = traversal.traverse(objToBaseVar);

        FactGeneration factGeneration = new FactGeneration();
        ObjCollector objCollector = new ObjCollector(maxMatchLayer, moonData, factGeneration);
        ObjCollector.ObjCollectionDetails collectionDetails = objCollector.analyze(traversalRet);



        

        if (!enableMoonLight) {
            Set<Obj> prObjs = new HashSet<>(collectionDetails.prObjs());
            writeMoonResults(prObjs, outputFile);
            factGeneration.generateFacts(outDir);
            return;
        }

        PartialCtxCollector ctxCollector = new PartialCtxCollector(moonData, collectionDetails, maxMatchLayer, factGeneration);

        MultiMap<Obj, Obj> partialPRObjToCtx =
                Timer.runAndCount(ctxCollector::analyze, "#Partial Ctx Collection");


        statistics(moonData, collectionDetails, partialPRObjToCtx, pta, maxMatchLayer);

        factGeneration.generateFacts(outDir);
        writeMoonLightResults(partialPRObjToCtx, outputFile);
    }



    private static void statistics(MoonDataConstructor.MoonDataStructure moonData,
                                   ObjCollector.ObjCollectionDetails collectionDetails,
                                   MultiMap<Obj, Obj> partialPRObjToCtx, DoopPointsToAnalysisForMoon pta,
                                   int maxMatchLayer) {


        int allCtxs = 0;
        int allSelectedCtxs = 0;
        float maxSelectedCtxPercent = 0;
        float minSelectedCtxPercent = 1;

        int numObjCtxPartial = 0;
        int numObjCtxZero = 0;

        for (Obj prObj : collectionDetails.prObjs()) {
            if (prObj.getType() instanceof DoopArrayType) {
                // array objs are not considered in MoonLight
                Collection<Obj> ctxs = moonData.oag().predsOf(prObj);
                if (maxMatchLayer == 1) {
                    allCtxs += ctxs.size();
                    allSelectedCtxs += ctxs.size();
                } else {
                    int ctxNum = ctxs.stream().map(fo -> moonData.oag().predsOf(fo)).map(Collection::size).reduce(0, Integer::sum);
                    allCtxs += ctxNum;
                    allSelectedCtxs += ctxNum;
                }
            } else {
                int ctxNum;
                int selectedCtxNum;
                if (maxMatchLayer == 1) {
                    // 2obj
                    Collection<Obj> ctxs = moonData.oag().predsOf(prObj);
                    selectedCtxNum = Math.toIntExact(partialPRObjToCtx.get(prObj).stream().filter(ctxs::contains).count());
                    ctxNum = ctxs.size();
                } else if (maxMatchLayer == 2) {
                    // 3obj
                    Collection<Obj> firstLayerObjs = moonData.oag().predsOf(prObj);
                    Set<Obj> selectedFirstLayerObjs = partialPRObjToCtx.get(prObj);
                    ctxNum = firstLayerObjs.stream().map(fo -> moonData.oag().predsOf(fo)).map(Collection::size).reduce(0, Integer::sum);
                    selectedCtxNum = selectedFirstLayerObjs.stream().filter(firstLayerObjs::contains)
                            .map(fo -> moonData.oag().predsOf(fo)).map(Collection::size).reduce(0, Integer::sum);
                    if (selectedCtxNum > ctxNum) {
                        throw new RuntimeException("Selected Ctx Num > Ctx Num for obj: " + prObj.toString());
                    }
                } else {
                    throw new RuntimeException("Unsupported maxMatchLayer for MoonLight: " + maxMatchLayer);
                }
                allCtxs += ctxNum;
                allSelectedCtxs += selectedCtxNum;
                float selectedCtxPercent = (float) selectedCtxNum / (float) ctxNum;
                if (selectedCtxPercent > 1) {
                    throw new RuntimeException("Selected Ctx Percent > 1 for obj: " + prObj);
                }
                if (selectedCtxPercent < 1 && selectedCtxPercent > 0) {
                    numObjCtxPartial++;
                }
                if (selectedCtxPercent == 0) {
                    numObjCtxZero++;
                }
                if (selectedCtxPercent != 1 && selectedCtxPercent > maxSelectedCtxPercent) {
                    maxSelectedCtxPercent = selectedCtxPercent;
                }
                if (selectedCtxPercent < minSelectedCtxPercent) {
                    minSelectedCtxPercent = selectedCtxPercent;
                }
            }
        }


        logger.info("#Partial Precision-Relevant Objects: {}", partialPRObjToCtx.keySet().size());

        int size = 0;
        for (Obj prObj : partialPRObjToCtx.keySet()) {
            size += partialPRObjToCtx.get(prObj).size();
        }

        logger.info("#Total Partial Precision-Relevant Contexts: {}", size);


        logger.info("Total Contexts of PR Objs: {}", String.valueOf(allCtxs));
        logger.info("Total Selected Contexts of PR Objs: {}", String.valueOf(allSelectedCtxs));
        logger.info("Max Selected Context Percent of PR Objs: {}", String.valueOf(maxSelectedCtxPercent));
        logger.info("Min Selected Context Percent of PR Objs: {}", String.valueOf(minSelectedCtxPercent));
        logger.info("Num of PR Objs with Partial Selected Contexts: {}", String.valueOf(numObjCtxPartial));
        logger.info("Num of PR Objs with Zero Selected Contexts: {}", String.valueOf(numObjCtxZero));

    }



    private static void writeMoonResults(
            Set<Obj> results, File outputFile) {
        PrintWriter writer;
        try {
            writer = new PrintWriter(outputFile);
            results.stream()
                    .sorted(Comparator.comparing(Obj::toString))
                    .forEach(obj -> {
                        writer.write(obj.toString());
                        writer.write('\n');
                    });
            writer.flush();
            writer.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

    }

    private static void writeMoonLightResults(
            MultiMap<Obj, Obj> results, File outputFile) {
        PrintWriter writer;
        try {
            writer = new PrintWriter(outputFile);

            results.keySet().stream()
                    .sorted(Comparator.comparing(Obj::toString))
                    .forEach(allocatee -> {
                        results.get(allocatee).stream()
                                .sorted(Comparator.comparing(Obj::toString))
                                .forEach(ctxObj -> {
                                    writer.write(allocatee.toString());
                                    writer.write('\t');
                                    writer.write(ctxObj.toString());
                                    writer.write('\n');
                                });
                    });
            writer.flush();
            writer.close();
        } catch (FileNotFoundException e) {
            throw new RuntimeException(e);
        }

    }

}
