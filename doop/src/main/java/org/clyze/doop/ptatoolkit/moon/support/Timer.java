package org.clyze.doop.ptatoolkit.moon.support;

import java.util.function.Supplier;

public class Timer {

    private final String name;

    private long elapsedTime = 0;

    private long startTime;

    private boolean inCounting = false;

    public Timer(String name) {
        this.name = name;
    }

    public void start() {
        if (!inCounting) {
            inCounting = true;
            startTime = System.currentTimeMillis();
        }
    }

    public void stop() {
        if (inCounting) {
            elapsedTime += System.currentTimeMillis() - startTime;
            inCounting = false;
        }
    }

    public float inSecond() {
        return elapsedTime / 1000F;
    }

    public void clear() {
        elapsedTime = 0;
        inCounting = false;
    }

    @Override
    public String toString() {
        return String.format("[%s] elapsed time: %.2fs",
                name, inSecond());
    }

    public static <T> T runAndCount(Supplier<T> task, String taskName) {
        System.out.println(taskName + " starts ...");
        Timer timer = new Timer(taskName);
        timer.start();
        T result = task.get();
        timer.stop();
        System.out.println(taskName + " finishes, elapsed time: " +
                String.format("%.2fs", timer.inSecond()));
        return result;
    }


    public static void runAndCount(Runnable task, String taskName) {
        runAndCount(() -> {
            task.run();
            return null;
        }, taskName);
    }

}
