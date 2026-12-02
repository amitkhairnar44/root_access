package com.amitkhairnar.rootaccess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class RootChecksTest {

    private static Map<String, String> props(String... keyValues) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    @Test
    public void parsesGetpropOutput() {
        Map<String, String> p = RootChecks.parseGetprop(
                "[ro.debuggable]: [1]\n[ro.secure]: [0]\n[empty]: []\ngarbage line\n"
                        + "[ro.product.name]: [a [weird] name]\n");
        assertEquals("1", p.get("ro.debuggable"));
        assertEquals("0", p.get("ro.secure"));
        assertEquals("", p.get("empty"));
        assertEquals("a [weird] name", p.get("ro.product.name"));
        assertEquals(4, p.size());
        assertTrue(RootChecks.isDebuggable(p, "user"));
        assertTrue(RootChecks.isInsecure(p));
        assertTrue(RootChecks.parseGetprop(null).isEmpty());
    }

    @Test
    public void productionPropsAreClean() {
        Map<String, String> p = props("ro.debuggable", "0", "ro.secure", "1",
                "ro.boot.verifiedbootstate", "green", "ro.boot.flash.locked", "1");
        assertFalse(RootChecks.isDebuggable(p, "user"));
        assertTrue(RootChecks.isDebuggable(p, "userdebug"));
        assertTrue(RootChecks.isDebuggable(props(), "eng"));
        assertFalse(RootChecks.isInsecure(p));
        assertFalse(RootChecks.isBootloaderUnlocked(p));
        assertFalse(RootChecks.isSelinuxPermissive("1", p));
    }

    @Test
    public void detectsUnlockedBootloader() {
        assertTrue(RootChecks.isBootloaderUnlocked(props("ro.boot.verifiedbootstate", "orange")));
        assertTrue(RootChecks.isBootloaderUnlocked(props("ro.boot.flash.locked", "0")));
        assertTrue(RootChecks.isBootloaderUnlocked(props("ro.boot.vbmeta.device_state", "unlocked")));
    }

    @Test
    public void detectsPermissiveSelinux() {
        assertTrue(RootChecks.isSelinuxPermissive("0\n", props()));
        assertTrue(RootChecks.isSelinuxPermissive(null, props("ro.boot.selinux", "permissive")));
        assertFalse(RootChecks.isSelinuxPermissive(null, props()));
    }

    @Test
    public void findsMagiskAndKernelSuMounts() {
        String mounts = ""
                + "/dev/block/dm-0 / ext4 ro,seclabel,relatime 0 0\n"
                + "magisk /system/bin tmpfs rw,seclabel,relatime,mode=755 0 0\n"
                + "magisk /system/bin tmpfs rw,seclabel,relatime,mode=755 0 0\n"
                + "KSU /system/etc overlay ro,lowerdir=/data/adb/modules/foo/system/etc 0 0\n"
                + "/dev/block/dm-5 /data ext4 rw,seclabel 0 0\n";
        List<String> found = RootChecks.findRootMounts(mounts);
        assertEquals(Arrays.asList("magisk on /system/bin", "KSU on /system/etc"), found);
        assertFalse(RootChecks.isSystemWritable(mounts));
    }

    @Test
    public void cleanMountsHaveNoRootSignals() {
        String mounts = ""
                + "/dev/block/dm-0 / ext4 ro,seclabel,relatime 0 0\n"
                + "tmpfs /dev tmpfs rw,seclabel,nosuid 0 0\n"
                + "/dev/block/dm-5 /data f2fs rw,lazytime 0 0\n";
        assertTrue(RootChecks.findRootMounts(mounts).isEmpty());
        assertFalse(RootChecks.isSystemWritable(mounts));
        assertTrue(RootChecks.findRootMounts(null).isEmpty());
    }

    @Test
    public void detectsWritableSystem() {
        assertTrue(RootChecks.isSystemWritable("/dev/block/dm-0 /system ext4 rw,seclabel 0 0\n"));
        assertTrue(RootChecks.isSystemWritable("/dev/block/dm-0 / ext4 rw,seclabel 0 0\n"));
        // Old devices mount a rootfs / read-write; that is normal.
        assertFalse(RootChecks.isSystemWritable("rootfs / rootfs rw,seclabel 0 0\n"));
    }

    @Test
    public void findsHookingFrameworksInMaps() {
        String maps = ""
                + "7f00000000-7f00001000 r-xp 00000000 fd:00 123 /system/lib64/libc.so\n"
                + "7f00002000-7f00003000 r-xp 00000000 fd:00 124 /data/local/tmp/frida-agent-64.so\n"
                + "7f00004000-7f00005000 r--p 00000000 fd:00 125 /data/adb/lspd/framework/lspd.dex\n"
                + "7f00006000-7f00007000 r-xp 00000000 fd:00 126 /data/adb/modules/zygisk/libzygisk.so\n"
                + "7f00008000-7f00009000 rw-p 00000000 00:00 0 [anon:scudo]\n";
        assertEquals(Arrays.asList("Frida", "LSPosed", "Zygisk"),
                RootChecks.findHookFrameworks(maps, Collections.<String>emptyList()));
    }

    @Test
    public void ignoresAppPathsThatOnlyLookLikeHooks() {
        String maps = "7f-80 r-xp 0 fd:00 1 /data/app/com.example.gadgetshop-1/base.apk\n"
                + "7f-80 r-xp 0 fd:00 1 /data/app/com.example.gadgetshop-1/lib/arm64/libapp.so\n";
        assertTrue(RootChecks.findHookFrameworks(maps, null).isEmpty());
    }

    @Test
    public void findsFridaByThreadName() {
        List<String> threads = new ArrayList<>(Arrays.asList("main", "RenderThread", "gum-js-loop"));
        assertEquals(Collections.singletonList("Frida"), RootChecks.findHookFrameworks(null, threads));
        assertTrue(RootChecks.findHookFrameworks(null, Arrays.asList("main", "Binder:1")).isEmpty());
    }

    @Test
    public void detectsEmulators() {
        Map<String, String> none = props();
        assertTrue(RootChecks.isEmulator("google/sdk_gphone64_x86_64/emu64x:14/UE1A/1:userdebug/dev-keys",
                "sdk_gphone64_x86_64", "Google", "ranchu", "sdk_gphone64_x86_64", none));
        assertTrue(RootChecks.isEmulator("generic/sdk/generic:4.4/KK/1:eng/test-keys",
                "Android SDK built for x86", "unknown", "goldfish", "sdk", none));
        assertTrue(RootChecks.isEmulator("x", "y", "Genymotion", "vbox86", "vbox86p", none));
        assertTrue(RootChecks.isEmulator("x", "y", "z", "w", "v", props("ro.kernel.qemu", "1")));
        assertFalse(RootChecks.isEmulator("google/husky/husky:15/AP3A/1:user/release-keys",
                "Pixel 8 Pro", "Google", "husky", "husky", none));
    }
}
