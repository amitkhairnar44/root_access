package com.amitkhairnar.rootaccess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure parsing helpers behind {@link RootDetector}.
 *
 * <p>Nothing here touches the Android framework, the file system or other processes, so every
 * check can be unit tested on a plain JVM with sample {@code /proc} and {@code getprop} text.
 */
final class RootChecks {

    private RootChecks() {
    }

    /**
     * Words in a mount entry's source, mount point or options that only root solutions create.
     * Magisk names its tmpfs and overlay mounts "magisk" (or a "worker" dir under /debug_ramdisk),
     * KernelSU uses "KSU", APatch uses "APatch", and all three keep modules under /data/adb.
     */
    private static final String[] ROOT_MOUNT_MARKERS = {
            "magisk",
            "/debug_ramdisk",
            "/data/adb",
            "ksu",
            "kernelsu",
            "apatch",
            "/sbin/.core",
    };

    /**
     * Library names that hooking frameworks load into every process they inject. Matched against
     * {@code /proc/self/maps}, lower case.
     */
    private static final String[][] HOOK_LIBRARY_MARKERS = {
            {"frida", "Frida"},
            {"gum-js", "Frida"},
            {"gadget", "Frida"},
            {"lsposed", "LSPosed"},
            {"lspd", "LSPosed"},
            {"edxp", "EdXposed"},
            {"xposed", "Xposed"},
            {"riru", "Riru"},
            {"zygisk", "Zygisk"},
            {"substrate", "Substrate"},
    };

    /** Thread names Frida's agent creates in the process it attaches to. */
    private static final String[] FRIDA_THREAD_NAMES = {"gum-js-loop", "gmain", "gdbus", "pool-frida"};

    /**
     * Parses the output of {@code getprop} with no arguments, where each line looks like
     * {@code [ro.debuggable]: [0]}. Lines in any other shape are skipped.
     */
    static Map<String, String> parseGetprop(String text) {
        Map<String, String> props = new HashMap<>();
        if (text == null) return props;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (!line.startsWith("[")) continue;
            int keyEnd = line.indexOf("]: [");
            if (keyEnd < 0 || !line.endsWith("]")) continue;
            String key = line.substring(1, keyEnd);
            String value = line.substring(keyEnd + 4, line.length() - 1);
            props.put(key, value);
        }
        return props;
    }

    /**
     * {@code ro.debuggable=1}, or a userdebug or eng build type ({@code Build.TYPE}), so adb can
     * become root. The build type covers devices where apps can't read the property.
     */
    static boolean isDebuggable(Map<String, String> props, String buildType) {
        return "1".equals(props.get("ro.debuggable"))
                || "userdebug".equals(buildType)
                || "eng".equals(buildType);
    }

    /** {@code ro.secure=0}: adbd runs as root. */
    static boolean isInsecure(Map<String, String> props) {
        return "0".equals(props.get("ro.secure"));
    }

    /**
     * True when the bootloader reports it is unlocked. Root on modern devices needs an unlocked
     * bootloader, but many people unlock without rooting, so this is a weak signal on its own.
     */
    static boolean isBootloaderUnlocked(Map<String, String> props) {
        return "orange".equals(props.get("ro.boot.verifiedbootstate"))
                || "0".equals(props.get("ro.boot.flash.locked"))
                || "unlocked".equals(props.get("ro.boot.vbmeta.device_state"));
    }

    /**
     * True when SELinux is permissive, from {@code /sys/fs/selinux/enforce} ({@code enforce} may be
     * null when apps can't read it) or from boot properties.
     */
    static boolean isSelinuxPermissive(String enforce, Map<String, String> props) {
        if (enforce != null && "0".equals(enforce.trim())) return true;
        return "permissive".equalsIgnoreCase(props.get("ro.boot.selinux"))
                || "0".equals(props.get("ro.build.selinux.enforce"));
    }

    /**
     * True when the device looks like an emulator. Uses the same fields as Android Studio's
     * emulators (goldfish/ranchu hardware, sdk_gphone products) and Genymotion.
     */
    static boolean isEmulator(String fingerprint, String model, String manufacturer, String hardware,
                              String product, Map<String, String> props) {
        String fp = lower(fingerprint);
        String hw = lower(hardware);
        String prod = lower(product);
        String mdl = lower(model);
        return fp.startsWith("generic")
                || fp.contains("emulator")
                || fp.contains("sdk_gphone")
                || hw.equals("goldfish")
                || hw.equals("ranchu")
                || hw.contains("vbox")
                || prod.startsWith("sdk")
                || prod.contains("emulator")
                || prod.contains("simulator")
                || mdl.contains("android sdk built for")
                || lower(manufacturer).contains("genymotion")
                || "1".equals(props.get("ro.kernel.qemu"))
                || "1".equals(props.get("ro.boot.qemu"));
    }

    /**
     * Returns mount entries from {@code /proc/self/mounts} that root solutions create, formatted
     * as "source on mountpoint". Each distinct mount point is reported once.
     */
    static List<String> findRootMounts(String mounts) {
        Set<String> found = new LinkedHashSet<>();
        if (mounts == null) return new ArrayList<>(found);
        for (String line : mounts.split("\n")) {
            // Format: source mountpoint fstype options dump pass
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 4) continue;
            String haystack = (parts[0] + " " + parts[1] + " " + parts[3]).toLowerCase(Locale.ROOT);
            for (String marker : ROOT_MOUNT_MARKERS) {
                if (haystack.contains(marker)) {
                    found.add(parts[0] + " on " + parts[1]);
                    break;
                }
            }
        }
        return new ArrayList<>(found);
    }

    /**
     * Returns true if {@code /}, {@code /system}, {@code /vendor} or {@code /product} is mounted
     * read-write. A rootfs or tmpfs {@code /} on older devices is expected to be rw and is ignored.
     */
    static boolean isSystemWritable(String mounts) {
        if (mounts == null) return false;
        for (String line : mounts.split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 4) continue;
            String mountPoint = parts[1];
            if (!"/system".equals(mountPoint) && !"/".equals(mountPoint)
                    && !"/vendor".equals(mountPoint) && !"/product".equals(mountPoint)) {
                continue;
            }
            String fsType = parts[2];
            if ("/".equals(mountPoint) && ("rootfs".equals(fsType) || "tmpfs".equals(fsType))) {
                continue;
            }
            for (String option : parts[3].split(",")) {
                if ("rw".equals(option)) return true;
            }
        }
        return false;
    }

    /**
     * Returns the hooking frameworks whose libraries are mapped into this process, from the text of
     * {@code /proc/self/maps}, plus Frida if one of its thread names is present.
     */
    static List<String> findHookFrameworks(String maps, List<String> threadNames) {
        Set<String> found = new LinkedHashSet<>();
        if (maps != null) {
            for (String line : maps.split("\n")) {
                int slash = line.indexOf('/');
                if (slash < 0) continue;
                // Only look at the file name, so a path like /data/app/com.example.gadgetshop is not a hit.
                String path = line.substring(slash).trim();
                String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (!name.endsWith(".so") && !name.endsWith(".jar") && !name.endsWith(".dex")) {
                    continue;
                }
                for (String[] marker : HOOK_LIBRARY_MARKERS) {
                    if (name.contains(marker[0])) {
                        found.add(marker[1]);
                    }
                }
            }
        }
        if (threadNames != null) {
            for (String thread : threadNames) {
                String t = thread == null ? "" : thread.trim();
                for (String fridaThread : FRIDA_THREAD_NAMES) {
                    if (t.equals(fridaThread)) {
                        found.add("Frida");
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
