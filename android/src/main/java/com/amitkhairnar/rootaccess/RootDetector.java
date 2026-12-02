package com.amitkhairnar.rootaccess;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks for signs of root without running {@code su}, so no superuser prompt is shown.
 *
 * <p>Every check only reads files, system properties or the package list. None of them
 * needs root, and none of them can trigger Magisk, KernelSU or APatch to ask the user.
 *
 * <p>The checks do file and process I/O, so call {@link #detect()} off the main thread.
 */
final class RootDetector {

    /** Places where an {@code su} binary is commonly installed. */
    private static final String[] SU_PATHS = {
            "/system/bin/su",
            "/system/xbin/su",
            "/system/sbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/system/bin/failsafe/su",
            "/system/sd/xbin/su",
            "/data/local/su",
            "/data/local/bin/su",
            "/data/local/xbin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/cache/su",
            "/dev/su",
    };

    /** Root manager apps. Keep in sync with the {@code <queries>} block in AndroidManifest.xml. */
    private static final String[] ROOT_MANAGER_PACKAGES = {
            "com.topjohnwu.magisk",          // Magisk
            "io.github.vvb2060.magisk",      // Magisk Alpha
            "io.github.huskydg.magisk",      // Kitsune Mask (Magisk Delta)
            "me.weishu.kernelsu",            // KernelSU
            "com.rifsxd.ksunext",            // KernelSU Next
            "me.bmax.apatch",                // APatch
            "eu.chainfire.supersu",          // SuperSU
            "com.koushikdutta.superuser",    // Koush Superuser
            "com.noshufou.android.su",       // ChainsDD Superuser
            "com.noshufou.android.su.elite",
            "com.thirdparty.superuser",
            "com.yellowes.su",
            "com.kingroot.kinguser",
            "com.kingo.root",
            "com.zhiqupk.root.global",
            "com.smedialink.oneclickroot",
            "com.alephzain.framaroot",
    };

    private final Context context;

    RootDetector(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Runs every check and returns a map that the Dart side turns into a {@code RootReport}. */
    Map<String, Object> detect() {
        List<String> suBinaries = findSuBinaries();
        List<String> rootApps = findRootManagerApps();
        boolean testKeys = isTestKeysBuild();
        boolean debuggable = "1".equals(getSystemProperty("ro.debuggable"));
        boolean insecure = "0".equals(getSystemProperty("ro.secure"));
        boolean systemWritable = isSystemWritable();

        Map<String, Object> report = new HashMap<>();
        report.put("suBinaries", suBinaries);
        report.put("rootManagerApps", rootApps);
        report.put("testKeys", testKeys);
        report.put("debuggable", debuggable);
        report.put("insecure", insecure);
        report.put("systemWritable", systemWritable);
        return report;
    }

    private List<String> findSuBinaries() {
        List<String> found = new ArrayList<>();
        for (String path : SU_PATHS) {
            if (new File(path).exists()) {
                found.add(path);
            }
        }
        // Also catch su anywhere on PATH, e.g. a Magisk or KernelSU mount we did not list.
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(":")) {
                if (dir.isEmpty()) continue;
                String candidate = (dir.endsWith("/") ? dir : dir + "/") + "su";
                if (!found.contains(candidate) && new File(candidate).exists()) {
                    found.add(candidate);
                }
            }
        }
        return found;
    }

    private List<String> findRootManagerApps() {
        List<String> found = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        for (String pkg : ROOT_MANAGER_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                found.add(pkg);
            } catch (PackageManager.NameNotFoundException ignored) {
                // Not installed, or hidden from us by package visibility.
            } catch (RuntimeException ignored) {
                // Some ROMs throw on odd package names; treat as not installed.
            }
        }
        return found;
    }

    private static boolean isTestKeysBuild() {
        String tags = Build.TAGS;
        return tags != null && tags.contains("test-keys");
    }

    /** Returns true if / or /system is mounted read-write. */
    private static boolean isSystemWritable() {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader("/proc/mounts"));
            String line;
            while ((line = reader.readLine()) != null) {
                // Format: device mountpoint fstype options dump pass
                String[] parts = line.split(" ");
                if (parts.length < 4) continue;
                String mountPoint = parts[1];
                if (!"/system".equals(mountPoint) && !"/".equals(mountPoint)) continue;
                // A tmpfs or overlay rootfs on older devices is expected to be rw.
                String fsType = parts[2];
                if ("/".equals(mountPoint) && ("rootfs".equals(fsType) || "tmpfs".equals(fsType))) {
                    continue;
                }
                for (String option : parts[3].split(",")) {
                    if ("rw".equals(option)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
            // /proc/mounts unreadable: no evidence either way.
        } finally {
            closeQuietly(reader);
        }
        return false;
    }

    /** Reads a system property with {@code getprop}, which needs no root. Returns "" on failure. */
    private static String getSystemProperty(String name) {
        Process process = null;
        BufferedReader reader = null;
        try {
            process = new ProcessBuilder("getprop", name).redirectErrorStream(true).start();
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line = reader.readLine();
            return line == null ? "" : line.trim();
        } catch (Exception ignored) {
            return "";
        } finally {
            closeQuietly(reader);
            if (process != null) {
                process.destroy();
            }
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Exception ignored) {
        }
    }
}
