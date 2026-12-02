package com.amitkhairnar.rootaccess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class RootSessionTest {

    private RootSession session;

    @Before
    public void open() throws Exception {
        session = RootSession.open(FakeSu.SHELL);
    }

    @After
    public void close() {
        session.close();
    }

    @Test
    public void keepsShellStateBetweenCommands() throws Exception {
        session.run("cd /tmp && export GREETING=hi", 5000, 0);
        RootShell.CommandResult r = session.run("echo $GREETING; pwd", 5000, 0);
        assertEquals("hi\n/tmp\n", r.stdout);
        assertFalse(session.isClosed());
    }

    @Test
    public void separatesOutputAndExitCodePerCommand() throws Exception {
        RootShell.CommandResult first = session.run("echo a; echo b >&2; false", 5000, 0);
        RootShell.CommandResult second = session.run("printf 'no newline'", 5000, 0);
        assertEquals(1, first.exitCode);
        assertEquals("a\n", first.stdout);
        assertEquals("b\n", first.stderr);
        assertEquals(0, second.exitCode);
        assertEquals("no newline", second.stdout);
        assertEquals("", second.stderr);
    }

    @Test
    public void commandsCannotReadTheNextCommand() throws Exception {
        RootShell.CommandResult r = session.run("cat; echo after", 5000, 0);
        assertEquals("after\n", r.stdout);
        assertEquals("still here\n", session.run("echo still here", 5000, 0).stdout);
    }

    @Test
    public void cutsOutputAtTheLimitAndStaysUsable() throws Exception {
        RootShell.CommandResult r = session.run("seq 1 100000", 10000, 4);
        assertEquals("1\n2\n", r.stdout);
        assertTrue(r.truncated);
        RootShell.CommandResult next = session.run("echo next", 5000, 4);
        assertEquals("next", next.stdout);
        assertTrue(next.truncated);
        assertEquals("ok\n", session.run("echo ok", 5000, 0).stdout);
    }

    @Test
    public void exitClosesTheSession() throws Exception {
        RootShell.CommandResult r = session.run("echo bye; exit 7", 5000, 0);
        assertEquals(7, r.exitCode);
        assertEquals("bye\n", r.stdout);
        assertTrue(session.isClosed());
        try {
            session.run("echo again", 5000, 0);
            fail("expected the session to be closed");
        } catch (RootSession.ClosedException expected) {
            // ok
        }
    }

    @Test
    public void timeoutClosesTheSession() throws Exception {
        try {
            session.run("sleep 10", 300, 0);
            fail("expected a timeout");
        } catch (RootShell.TimeoutException expected) {
            // ok
        }
        assertTrue(session.isClosed());
    }

    @Test
    public void deniedSuEndsTheFirstCommand() throws Exception {
        RootSession denied = RootSession.open(FakeSu.denying());
        try {
            RootShell.CommandResult r = denied.run("id -u", 5000, 0);
            assertEquals(1, r.exitCode);
            assertTrue(denied.isClosed());
        } finally {
            denied.close();
        }
    }
}
