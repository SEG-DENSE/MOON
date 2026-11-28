package org.clyze.doop.ptatoolkit.moon;

public class Options {

    public static final boolean isDebug = false;

    private String dbPath;
    private String cachePath;
    private String app;
    private String outPath;

    private String analysis = "";

    private String dbPath2;

    private int maxMatchLayer;
    private boolean isLight = false;
    public void setMaxMatchLayer(int maxMatchLayer) {
        this.maxMatchLayer = maxMatchLayer;
    }

    public int getMaxMatchLayer() {
        return maxMatchLayer;
    }

    public void setLight(boolean light) {
        isLight = light;
    }

    public boolean isLight() {
        return isLight;
    }

    public String getDbPath() {
        return dbPath;
    }

    public void setDbPath(String dbPath) {
        this.dbPath = dbPath;
    }

    public String getCachePath() {
        return cachePath;
    }

    public void setCachePath(String cachePath) {
        this.cachePath = cachePath;
    }

    public String getApp() {
        return app;
    }

    public void setApp(String app) {
        this.app = app;
    }

    public String getOutPath() {
        return outPath;
    }

    public String getOutputFile() {
        return maxMatchLayer + "-" + (isLight ? "MoonLight" : "Moon") + "Result.facts";
    }

    public void setOutPath(String outPath) {
        this.outPath = outPath;
    }

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }


    public void setDbPath2(String dbPath2) {
        this.dbPath2 = dbPath2;
    }

    public String getDbPath2() {
        return dbPath2;
    }



    public static Options parse(String[] args) {
        Options opt = new Options();
        for (int i = 0; i < args.length; ++i) {
            if (args[i].equals("-db")) {
                i = shift(args, i);
                opt.setDbPath(args[i]);
            } else if (args[i].equals("-cache")) {
                i = shift(args, i);
                opt.setCachePath(args[i]);
            } else if (args[i].equals("-app")) {
                i = shift(args, i);
                opt.setApp(args[i]);
            } else if (args[i].equals("-out")) {
                i = shift(args, i);
                opt.setOutPath(args[i]);
            } else if (args[i].equals("-a")) {
                i = shift(args, i);
                opt.setAnalysis(args[i]);
            } else if (args[i].equals("-db2")) {
                i = shift(args, i);
                opt.setDbPath2(args[i]);
            } else if (args[i].equals("-maxMatchLayer")) {
                i = shift(args, i);
                opt.setMaxMatchLayer(Integer.parseInt(args[i]));
            } else if (args[i].equals("-isLight")) {
                opt.setLight(true);
            }
            else {
                throw new RuntimeException("Unexpected options: " + args[i]);
            }
        }
        return opt;
    }

    private static int shift(String[] args, int index) {
        if (args.length == index + 1) {
            System.err.println("error: option " + args[index]
                    + " requires an argument");
            System.exit(1);
        }

        return index + 1;
    }
}
