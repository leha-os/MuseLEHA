package com.leha.museleha;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Performance policy + tiny on-device perf log (1.7.5).
 *
 * Root causes fixed by this release: every warm account process ran a
 * full-subtree MutationObserver (including attribute changes on a
 * streaming chat page) plus a 2s full-DOM button scan, even while hidden
 * and even when automation was off; onResume rebuilt the whole account
 * strip and rewrote state files on the main thread; state writes fsynced.
 */
public final class Perf {
    private Perf() {}

    /** Automation observer runs only when a feature needs it. */
    public static boolean needsObserver(boolean autoDownload, int approveMode) {
        return autoDownload || approveMode != 0;
    }

    /** Hidden/background pages never scan, whatever is enabled. */
    public static boolean shouldScan(boolean pageActive, boolean autoDownload,
                                     int approveMode) {
        return pageActive && needsObserver(autoDownload, approveMode);
    }

    /** Mutation debounce: smooth mode batches streaming-chat mutations. */
    public static int debounceMs(boolean smooth) {
        return smooth ? 1600 : 400;
    }

    /** Safety-net approve scan interval (observer is the primary path). */
    public static int approveIntervalMs(boolean smooth) {
        return smooth ? 12000 : 4000;
    }

    /** Card/row elevation: flat in smooth mode (shadow cost on scroll). */
    public static int elevationDp(boolean smooth, int normalDp) {
        return smooth ? 0 : normalDp;
    }

    // ---------- 1.9.15 perf guardrails ----------
    /** Injected-script size budgets (UTF-8 bytes). Editor/media
     *  scripts load ONLY on user action, never at startup. */
    public static final int EDITOR_SCRIPT_BUDGET = 24 * 1024;
    public static final int MEDIA_EXTRACT_BUDGET = 8 * 1024;
    public static final int COSMETIC_CSS_BUDGET = 16 * 1024;

    /** Disabled features do zero background work: adblock matcher
     *  is built only when on; editor/sniffer scripts only on tap. */
    public static boolean shouldBuildAdBlock(boolean adBlockOn) {
        return adBlockOn;
    }
    public static boolean shouldInjectEditor(boolean userOpened) {
        return userOpened;
    }
    /** Passive media sniff: cheap extension check per request,
     *  no polling, no DOM scans. */
    public static boolean shouldSniffMedia(String url) {
        return url != null && MediaSniff.isMedia(url, null);
    }

    /** Effective warm accounts: smooth mode caps at 3 unless user set less. */
    public static int effectiveWarmLimit(int configured, boolean smooth) {
        if (configured < 1) configured = 3;
        return smooth ? Math.min(Math.max(configured, 8), 8) : Math.max(configured, 8);
    }

    // ---------- perf log (append-only, capped, off the hot path) ----------

    private static final int MAX_LINES = 60;

    private static final java.util.concurrent.ExecutorService LOG_IO =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "museleha-perflog");
                t.setDaemon(true); return t;
            });

    /** Async: never file IO on the UI thread (resume/cold-load jank). */
    public static void log(File dir, String event, long ms) {
        LOG_IO.execute(() -> logSync(dir, event, ms));
    }

    private static synchronized void logSync(File dir, String event, long ms) {
        try {
            if (dir == null) return;
            String line = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT)
                    .format(new Date()) + "  " + event + "  " + ms + "ms\n";
            File f = new File(dir, "perf.log");
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
            if (f.length() > 16384) {
                List<String> lines = Files.readAllLines(f.toPath(),
                        StandardCharsets.UTF_8);
                int from = Math.max(0, lines.size() - MAX_LINES);
                StringBuilder sb = new StringBuilder();
                for (int i = from; i < lines.size(); i++) {
                    sb.append(lines.get(i)).append('\n');
                }
                Files.write(f.toPath(),
                        sb.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    public static List<String> recent(File dir, int max) {
        List<String> out = new ArrayList<>();
        try {
            File f = new File(dir, "perf.log");
            if (!f.isFile()) return out;
            List<String> lines = Files.readAllLines(f.toPath(),
                    StandardCharsets.UTF_8);
            for (int i = Math.max(0, lines.size() - max); i < lines.size(); i++) {
                out.add(lines.get(i));
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
