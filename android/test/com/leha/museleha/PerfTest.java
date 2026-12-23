package com.leha.museleha;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/** JVM tests for the 1.7.5 performance policy. */
public final class PerfTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        check(!Perf.needsObserver(false, 0), "no observer when automation off");
        check(Perf.needsObserver(true, 0), "observer for auto-download");
        check(Perf.needsObserver(false, 1), "observer for approve mode");
        check(!Perf.shouldScan(false, true, 1), "hidden page never scans");
        check(Perf.shouldScan(true, true, 0), "active page scans");
        check(!Perf.shouldScan(true, false, 0), "active but disabled: no scan");
        check(Perf.debounceMs(true) > Perf.debounceMs(false),
                "smooth debounce longer");
        check(Perf.approveIntervalMs(true) >= 5000, "smooth interval >=5s");
        check(Perf.elevationDp(true, 2) == 0, "smooth flat cards");
        check(Perf.elevationDp(false, 2) == 2, "normal elevation kept");
        check(Perf.effectiveWarmLimit(15, true) == 3, "smooth warm cap 3");
        check(Perf.effectiveWarmLimit(2, true) == 2, "user lower warm kept");
        check(Perf.effectiveWarmLimit(15, false) == 15, "non-smooth warm kept");
        check(Perf.effectiveWarmLimit(0, true) == 3, "warm default 3");

        File dir = Files.createTempDirectory("perf-test").toFile();
        Perf.log(dir, "resume acc01", 12);
        Perf.log(dir, "switch acc02", 34);
        List<String> lines = Perf.recent(dir, 10);
        check(lines.size() == 2, "perf log lines");
        check(lines.get(1).contains("switch acc02")
                && lines.get(1).contains("34ms"), "perf log content");
        check(Perf.recent(new File(dir, "missing"), 5).isEmpty(),
                "perf log missing dir safe");
        System.out.println("PerfTest " + passed + "/" + passed + " PASS");
    }
}
