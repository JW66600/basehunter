package dev.basehunter.util;

import dev.basehunter.BaseHunter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * If the game thread stops ticking for 4 seconds, writes what it was doing (its stack trace) to
 * config/basehunter-freeze.txt and the log. Shows exactly which mod caused a "not responding" freeze.
 */
public final class FreezeWatchdog {
    private static volatile long lastTick = System.currentTimeMillis();
    private static Thread gameThread;

    private FreezeWatchdog() {}

    public static void tick() { lastTick = System.currentTimeMillis(); }

    public static void start(Path configDir) {
        gameThread = Thread.currentThread();
        Thread t = new Thread(() -> {
            boolean reported = false;
            while (true) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                long stuck = System.currentTimeMillis() - lastTick;
                if (stuck < 4000) { reported = false; continue; }
                if (reported) continue;
                reported = true;
                StringBuilder sb = new StringBuilder();
                sb.append("Game thread frozen for ").append(stuck).append(" ms at ").append(LocalDateTime.now()).append('\n');
                for (StackTraceElement el : gameThread.getStackTrace()) sb.append("    at ").append(el).append('\n');
                BaseHunter.LOG.error("[Freeze watchdog] {}", sb);
                try {
                    Files.writeString(configDir.resolve("basehunter-freeze.txt"), sb.toString(), StandardCharsets.UTF_8);
                } catch (Exception ignored) {}
            }
        }, "BaseHunter-FreezeWatchdog");
        t.setDaemon(true);
        t.start();
    }
}
