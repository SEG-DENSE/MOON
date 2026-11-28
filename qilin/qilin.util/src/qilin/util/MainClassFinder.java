package qilin.util;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Scanner;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public class MainClassFinder {

    public static List<String> findMainFromMetaInfo(String appPath) {
        List<String> mainClasses = new ArrayList<>();
        try {
            JarFile jar = new JarFile(appPath);
            Enumeration<JarEntry> allEntries = jar.entries();
            while (allEntries.hasMoreElements()) {
                JarEntry entry = allEntries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".MF")) {
                    continue;
                }
                String urlstring = "jar:file:" + appPath + "!/" + name;
                URL url = new URL(urlstring);
                Scanner scanner = new Scanner(url.openStream());
                while (scanner.hasNext()) {
                    String string = scanner.next();
                    if ("Main-Class:".equals(string) && scanner.hasNext()) {
                        var c = scanner.next();
                        mainClasses.add(c);
//                        break;
                    }
                }
//                if (mainClass == null) {
//                    System.out.println("cannot find meta info.");
//                }
                scanner.close();
//                break;
            }
            jar.close();
        } catch (IOException e) {
            System.out.println("cannot find meta info.");
        }
        return mainClasses;
    }


    private void a(){
        //            System.out.println("Finding main class from application paths...");
//            var mainClassSet = appConfig.APP_PATH.stream().map(PTAUtils::findMainFromMetaInfo).flatMap(List::stream).toList();
//
////            PTAScene.v().addClassWithMainMethod(mainClassSet);
//            // TODO: try to add all the main method to the entry points using class PTAScene.
//            if(mainClassSet.isEmpty()){
//                throw new RuntimeException("No main class found in the application paths.");
//            }else if(mainClassSet.size() == 1){
//                appConfig.MAIN_CLASS = mainClassSet.iterator().next();
//                System.out.println("Found only one main class: " + appConfig.MAIN_CLASS);
//
//            }else{
//                StringBuilder sb = new StringBuilder();
//                for(String mc: mainClassSet){
//                    sb.append(mc).append("\n");
//                }
//                appConfig.MAIN_CLASS = mainClassSet.iterator().next();
//                throw new RuntimeException("Multiple main classes found in the application paths:\n" + sb);
//            }
    }
    private void getMainMethodForEachAppClass(){
//
//        if(PTAConfig.v().getAppConfig().MAIN_CLASS == null){
//            System.out.println("Finding main class from application paths...");
//
//            NumberedString sigMain = Scene.v().getSubSigNumberer().findOrAdd("void main(java.lang.String[])");
//            System.out.println("Main method signature: " + sigMain);
//            int counter = 0;
//            for (SootClass applicationClass : PTAScene.v().getApplicationClasses()) {
//                var mainMtd = applicationClass.getMethodUnsafe(sigMain);
//                if (mainMtd != null) {
//                    System.out.println("Found #" + (++counter) + " main class: " + applicationClass.getName());
//                }
//            }
//
//            System.out.println("Total main classes found: " + counter + ". Exiting...");
//            System.exit(0);
//        }
    }
}
