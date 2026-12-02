package com.amitkhairnar.rootaccess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

public class RootProcessTest {

    /** Collects what the process reports. */
    private static final class Recorder implements RootProcess.Listener {
        final List<String> stdout = new ArrayList<>();
        final List<String> stderr = new ArrayList<>();
        final CountDownLatch exited = new CountDownLatch(1);
        volatile int exitCode = Integer.MIN_VALUE;

        @Override
        public synchronized void onLines(String stream, List<String> lines) {
            ("stderr".equals(stream) ? stderr : stdout).addAll(lines);
        }

        @Override
        public void onExit(int code) {
            exitCode = code;
            exited.countDown();
        }

        void await() throws InterruptedException {
            assertTrue("process did not exit", exited.await(10, TimeUnit.SECONDS));
        }
    }

    @Test
    public void deliversLinesThenExitCode() throws Exception {
        Recorder rec = new Recorder();
        RootProcess.start(FakeSu.SHELL, "echo one; echo two >&2; printf 'three'; exit 4", rec);
        rec.await();
        assertEquals(4, rec.exitCode);
        List<String> expectedOut = new ArrayList<>();
        expectedOut.add("one");
        expectedOut.add("three");
        assertEquals(expectedOut, rec.stdout);
        assertEquals(1, rec.stderr.size());
        assertEquals("two", rec.stderr.get(0));
    }

    @Test
    public void deliversManyLinesInOrder() throws Exception {
        Recorder rec = new Recorder();
        RootProcess.start(FakeSu.SHELL, "seq 1 50000", rec);
        rec.await();
        assertEquals(50000, rec.stdout.size());
        assertEquals("1", rec.stdout.get(0));
        assertEquals("50000", rec.stdout.get(49999));
    }

    @Test
    public void killStopsTheCommand() throws Exception {
        Recorder rec = new Recorder();
        RootProcess process = RootProcess.start(FakeSu.SHELL, "exec sleep 30", rec);
        process.kill();
        rec.await();
        assertTrue(rec.exitCode != 0);
    }

    @Test(expected = IOException.class)
    public void missingSuThrowsIOException() throws Exception {
        RootProcess.start("/nonexistent/su", "id", new Recorder());
    }
}
