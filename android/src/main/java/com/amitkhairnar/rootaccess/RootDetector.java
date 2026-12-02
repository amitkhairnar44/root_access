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
 * <p>Every check only reads files, system properties, this process's own /proc entries or the
 * package list. None of them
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
        Map<String, String> props = RootChecks.parseGetprop(runGetprop());
        fillMissingProps(props);
        String mounts = readFile("/proc/self/mounts");
        if (mounts == null) mounts = readFile("/proc/mounts");

        Map<String, Object> report = new HashMap<>();
        // Strong signals.
        report.put("suBinaries", findSuBinaries());
        report.put("rootManagerApps", findRootManagerApps());
        report.put("systemWritable", RootChecks.isSystemWritable(mounts));
        report.put("rootMounts", RootChecks.findRootMounts(mounts));
        // Code injected into this process.
        report.put("hookFrameworks", RootChecks.findHookFrameworks(
                readFile("/proc/self/maps"), readThreadNames()));
        // Weak signals.
        report.put("testKeys", isTestKeysBuild());
        report.put("debuggable", RootChecks.isDebuggable(props, Build.TYPE));
        report.put("insecure", RootChecks.isInsecure(props));
        report.put("bootloaderUnlocked", RootChecks.isBootloaderUnlocked(props));
        report.put("selinuxPermissive", RootChecks.isSelinuxPermissive(
                readFile("/sys/fs/selinux/enforce"), props));
        // Context, not a root signal.
        report.put("emulator", RootChecks.isEmulator(Build.FINGERPRINT, Build.MODEL,
                Build.MANUFACTURER, Build.HARDWARE, Build.PRODUCT, props));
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

    /** Properties the checks read. getprop can leave some out when SELinux hides them from apps. */
    private static final String[] CHECKED_PROPS = {
            "ro.debuggable",
            "ro.secure",
            "ro.boot.verifiedbootstate",
            "ro.boot.flash.locked",
            "ro.boot.vbmeta.device_state",
            "ro.boot.selinux",
            "ro.build.selinux.enforce",
            "ro.kernel.qemu",
            "ro.boot.qemu",
    };

    /**
     * Reads any checked property that getprop's listing did not include through
     * {@code android.os.SystemProperties}, which apps can call by reflection.
     */
    private static void fillMissingProps(Map<String, String> props) {
        java.lang.reflect.Method get;
        try {
            get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
        } catch (Throwable e) {
            return;
        }
        for (String key : CHECKED_PROPS) {
            String current = props.get(key);
            if (current != null && !current.isEmpty()) continue;
            try {
                Object value = get.invoke(null, key);
                if (value instanceof String && !((String) value).isEmpty()) {
                    props.put(key, (String) value);
                }
            } catch (Throwable ignored) {
                // Hidden API blocked or property unreadable: no evidence either way.
            }
        }
    }

    /** Names of this process's threads, from /proc/self/task/<tid>/comm. */
    private static List<String> readThreadNames() {
        List<String> names = new ArrayList<>();
        File[] tasks = new File("/proc/self/task").listFiles();
        if (tasks == null) return names;
        for (File task : tasks) {
            String comm = readFile(task.getPath() + "/comm");
            if (comm != null) names.add(comm.trim());
        }
        return names;
    }

    /** Reads a whole file as text, or returns null if it can't be read (common under SELinux). */
    private static String readFile(String path) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(path));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (Exception ignored) {
            return null;
        } finally {
            closeQuietly(reader);
        }
    }

    /**
     * Returns the output of {@code getprop} with no arguments, which lists every system property in
     * one call and needs no root. Returns "" on failure.
     */
    private static String runGetprop() {
        Process process = null;
        BufferedReader reader = null;
        try {
            process = new ProcessBuilder("getprop").redirectErrorStream(true).start();
            process.getOutputStream().close();
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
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
