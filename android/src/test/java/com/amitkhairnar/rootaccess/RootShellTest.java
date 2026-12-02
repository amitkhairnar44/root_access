package com.amitkhairnar.rootaccess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;

import org.junit.Test;

public class RootShellTest {

    private final RootShell shell = new RootShell(FakeSu.SHELL);

    @Test
    public void capturesStdoutStderrAndExitCode() throws Exception {
        RootShell.CommandResult r = shell.run("echo out; echo err >&2; exit 3", 5000, 0);
        assertEquals(3, r.exitCode);
        assertEquals("out\n", r.stdout);
        assertEquals("err\n", r.stderr);
        assertFalse(r.truncated);
    }

    @Test
    public void supportsPipesAndUtf8() throws Exception {
        RootShell.CommandResult r = shell.run("printf 'héllo wörld' | tr 'h' 'H'", 5000, 0);
        assertEquals(0, r.exitCode);
        assertEquals("Héllo wörld", r.stdout);
    }

    @Test
    public void cutsOutputAtTheLimit() throws Exception {
        RootShell.CommandResult r = shell.run("seq 1 100000", 10000, 6);
        assertEquals(0, r.exitCode);
        assertEquals("1\n2\n3\n", r.stdout);
        assertTrue(r.truncated);
    }

    @Test
    public void readsLargeOutputWithoutDeadlock() throws Exception {
        RootShell.CommandResult r = shell.run("seq 1 200000; seq 1 200000 >&2", 20000, 0);
        assertEquals(0, r.exitCode);
        assertTrue(r.stdout.endsWith("200000\n"));
        assertTrue(r.stderr.endsWith("200000\n"));
    }

    @Test
    public void timesOut() throws Exception {
        long start = System.currentTimeMillis();
        try {
            shell.run("sleep 10", 300, 0);
            fail("expected a timeout");
        } catch (RootShell.TimeoutException expected) {
            // ok
        }
        assertTrue(System.currentTimeMillis() - start < 5000);
    }

    @Test(expected = IOException.class)
    public void missingSuThrowsIOException() throws Exception {
        new RootShell("/nonexistent/su").run("id", 1000, 0);
    }

    @Test
    public void deniedAccessGivesNonZeroExitCode() throws Exception {
        RootShell.CommandResult r = new RootShell(FakeSu.denying()).run("id", 5000, 0);
        assertEquals(1, r.exitCode);
        assertEquals("Permission denied\n", r.stderr);
    }

    @Test
    public void isAccessGivenFollowsUid() throws Exception {
        assertTrue(new RootShell(FakeSu.granting()).isAccessGiven(5000));
        assertFalse(new RootShell(FakeSu.denying()).isAccessGiven(5000));
        assertFalse(new RootShell("/nonexistent/su").isAccessGiven(5000));
    }

    @Test
    public void requestAccessReportsEachOutcome() throws Exception {
        assertEquals("granted", new RootShell(FakeSu.granting()).requestAccess(5000));
        assertEquals("denied", new RootShell(FakeSu.denying()).requestAccess(5000));
        assertEquals("notRooted", new RootShell("/nonexistent/su").requestAccess(5000));
        assertEquals("timedOut",
                new RootShell(FakeSu.script("sleep 10")).requestAccess(300));
    }
}
