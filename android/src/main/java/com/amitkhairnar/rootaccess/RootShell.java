package com.amitkhairnar.rootaccess;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * Minimal in-house replacement for RootTools: runs shell commands through {@code su}
 * and captures stdout, stderr and the exit code.
 *
 * <p>All methods block, so call them from a background thread.
 */
final class RootShell {

    /** Outcome of a command run through {@code su}. */
    static final class CommandResult {
        final int exitCode;
        final String stdout;
        final String stderr;

        CommandResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }
    }

    /** Thrown when the command did not finish within the timeout. */
    static final class TimeoutException extends Exception {
        TimeoutException(long timeoutMs) {
            super("Root command timed out after " + timeoutMs + " ms");
        }
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static final long STREAM_DRAIN_MS = 2000;

    private final String suBinary;

    RootShell() {
        this("su");
    }

    /** Visible for tests, so a fake {@code su} can be used off-device. */
    RootShell(String suBinary) {
        this.suBinary = suBinary;
    }

    /**
     * Returns true when {@code su} runs and reports uid 0. On most devices this shows the
     * superuser prompt the first time it is called.
     */
    boolean isAccessGiven(long timeoutMs) {
        try {
            CommandResult result = run("id", timeoutMs);
            return result.exitCode == 0 && result.stdout.contains("uid=0");
        } catch (IOException | TimeoutException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Runs {@code command} in a root shell.
     *
     * @param timeoutMs maximum time to wait, or 0 to wait forever.
     * @throws IOException if {@code su} cannot be started (usually: the device is not rooted).
     * @throws TimeoutException if the command did not finish in time; the process is destroyed.
     */
    CommandResult run(String command, long timeoutMs)
            throws IOException, InterruptedException, TimeoutException {
        final Process process = new ProcessBuilder(suBinary).start();

        StreamCollector out = new StreamCollector(process.getInputStream());
        StreamCollector err = new StreamCollector(process.getErrorStream());
        out.start();
        err.start();

        // Pass the command on stdin rather than with "su -c", which some su builds mangle.
        // "exit $?" isn't needed: the shell exits with the last command's status on EOF.
        OutputStream stdin = process.getOutputStream();
        try {
            stdin.write(command.getBytes(UTF8));
            stdin.write('\n');
            stdin.flush();
        } catch (IOException ignored) {
            // su may exit before reading stdin, e.g. when access is denied. The exit code says why.
        } finally {
            try {
                stdin.close();
            } catch (IOException ignored) {
            }
        }

        int exitCode;
        try {
            exitCode = waitFor(process, timeoutMs);
        } catch (InterruptedException e) {
            process.destroy();
            throw e;
        }
        if (exitCode == Integer.MIN_VALUE) {
            process.destroy();
            throw new TimeoutException(timeoutMs);
        }

        // A background child can keep the pipes open after the shell exits, so don't wait forever.
        long drainDeadline = System.currentTimeMillis() + STREAM_DRAIN_MS;
        out.join(STREAM_DRAIN_MS);
        err.join(Math.max(1, drainDeadline - System.currentTimeMillis()));
        return new CommandResult(exitCode, out.text(), err.text());
    }

    /** Process.waitFor(long, TimeUnit) needs API 26, so wait on a helper thread instead. */
    private static int waitFor(final Process process, long timeoutMs) throws InterruptedException {
        if (timeoutMs <= 0) {
            return process.waitFor();
        }
        final int[] code = {Integer.MIN_VALUE};
        Thread waiter = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    code[0] = process.waitFor();
                } catch (InterruptedException ignored) {
                    // Timed out; the caller destroys the process.
                }
            }
        }, "root_access-wait");
        waiter.start();
        waiter.join(timeoutMs);
        if (waiter.isAlive()) {
            waiter.interrupt();
            return Integer.MIN_VALUE;
        }
        return code[0];
    }

    /** Drains a stream on its own thread so a full pipe buffer never blocks the process. */
    private static final class StreamCollector extends Thread {
        private final InputStream in;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        StreamCollector(InputStream in) {
            super("root_access-stream");
            this.in = in;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[8192];
            try {
                int n;
                while ((n = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, n);
                }
            } catch (IOException ignored) {
                // Stream closed when the process was destroyed.
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }

        String text() {
            return new String(buffer.toByteArray(), UTF8);
        }
    }
}
