package com.amitkhairnar.rootaccess;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * One long-lived {@code su} shell that runs many commands, so the superuser app is asked once
 * and each command skips the cost of starting {@code su}.
 *
 * <p>Commands run one at a time, in the order they arrive, and share the shell's state: a
 * {@code cd} or {@code export} in one command is seen by the next. Each command's stdin is
 * {@code /dev/null}, so a command that reads input can't swallow the next command.
 *
 * <p>After each command the shell prints a random marker with the exit code to stdout and the
 * same marker to stderr. Output up to the marker belongs to the command. If the shell exits
 * instead (the command ran {@code exit}, or a syntax error ended the shell), the session closes.
 *
 * <p>All methods block, so call them from a background thread.
 */
final class RootSession {

    /** Thrown when the session's shell has exited or was closed. */
    static final class ClosedException extends Exception {
        ClosedException() {
            super("Root session is closed");
        }
    }

    private static final byte RECORD_SEPARATOR = 0x1e;

    private final Process process;
    private final OutputStream stdin;
    private final MarkerStream out;
    private final MarkerStream err;
    private volatile boolean closed;

    private RootSession(Process process) {
        this.process = process;
        this.stdin = process.getOutputStream();
        this.out = new MarkerStream(process.getInputStream());
        this.err = new MarkerStream(process.getErrorStream());
        out.start();
        err.start();
    }

    /**
     * Starts the shell. Throws IOException when {@code su} can't be started, which usually means
     * the device isn't rooted. Whether access was granted shows up on the first {@link #run}.
     */
    static RootSession open(String suBinary) throws IOException {
        return new RootSession(new ProcessBuilder(suBinary).start());
    }

    boolean isClosed() {
        return closed;
    }

    /**
     * Runs {@code command} in the shell and waits for it to finish.
     *
     * @param timeoutMs maximum time to wait, or 0 to wait forever. On timeout the shell is killed
     *     and the session is closed, since the shell's state is unknown.
     * @param maxOutputBytes keep at most this many bytes of stdout and of stderr, or 0 for no limit.
     */
    synchronized RootShell.CommandResult run(String command, long timeoutMs, int maxOutputBytes)
            throws IOException, InterruptedException, RootShell.TimeoutException, ClosedException {
        if (closed) throw new ClosedException();

        String id = UUID.randomUUID().toString().replace("-", "");
        byte[] marker = (((char) RECORD_SEPARATOR) + id).getBytes(RootShell.UTF8);
        out.begin(marker, maxOutputBytes);
        err.begin(marker, maxOutputBytes);

        // printf's \036 is the record separator that starts the marker. "$?" is expanded before
        // printf runs, so it is the command's exit code.
        String script = "{\n" + command + "\n} </dev/null\n"
                + "printf '\\036%s:%d\\n' " + id + " \"$?\"\n"
                + "printf '\\036%s\\n' " + id + " >&2\n";
        try {
            stdin.write(script.getBytes(RootShell.UTF8));
            stdin.flush();
        } catch (IOException e) {
            // The shell has exited, e.g. access was denied or an earlier command ran "exit".
        }

        long deadline = timeoutMs > 0 ? System.currentTimeMillis() + timeoutMs : 0;
        boolean outDone;
        boolean errDone;
        try {
            outDone = out.await(deadline);
            errDone = err.await(deadline);
        } catch (InterruptedException e) {
            close();
            throw e;
        }
        if (!outDone || !errDone) {
            close();
            throw new RootShell.TimeoutException(timeoutMs);
        }

        if (out.markerFound()) {
            return new RootShell.CommandResult(out.exitCode(), out.text(), err.text(),
                    out.truncated() || err.truncated());
        }

        // No marker: the shell exited during the command. Its exit status is the command's.
        closed = true;
        int exitCode;
        try {
            exitCode = waitForExit(deadline);
        } finally {
            process.destroy();
        }
        return new RootShell.CommandResult(exitCode, out.text(), err.text(),
                out.truncated() || err.truncated());
    }

    /** Ends the shell. Safe to call more than once. */
    void close() {
        closed = true;
        try {
            stdin.close();
        } catch (IOException ignored) {
        }
        process.destroy();
    }

    private int waitForExit(long deadline) throws InterruptedException {
        while (true) {
            try {
                return process.exitValue();
            } catch (IllegalThreadStateException stillRunning) {
                if (deadlinePassed(deadline)) return -1;
                Thread.sleep(10);
            }
        }
    }

    private static boolean deadlinePassed(long deadline) {
        return deadline > 0 && System.currentTimeMillis() >= deadline;
    }

    /**
     * Reads one of the shell's output streams on its own thread and splits it into commands by
     * the marker. Bytes that arrive between commands (e.g. from a background job) are dropped.
     */
    private static final class MarkerStream extends Thread {
        private static final int IDLE = 0;
        private static final int SCANNING = 1;
        private static final int READING_CODE = 2;
        private static final int DONE = 3;

        private final InputStream in;
        private final ByteArrayOutputStream content = new ByteArrayOutputStream();
        private final StringBuilder code = new StringBuilder();

        private int state = IDLE;
        private byte[] marker;
        private int matched;
        private long received;
        private long contentLength;
        private int limit;
        private boolean ended;

        MarkerStream(InputStream in) {
            super("root_access-session");
            setDaemon(true);
            this.in = in;
        }

        synchronized void begin(byte[] marker, int limit) {
            this.marker = marker;
            this.limit = limit;
            this.matched = 0;
            this.received = 0;
            this.contentLength = -1;
            this.content.reset();
            this.code.setLength(0);
            this.state = ended ? DONE : SCANNING;
        }

        /** Waits until the marker line was read or the stream ended. False on timeout. */
        synchronized boolean await(long deadline) throws InterruptedException {
            while (state != DONE && !ended) {
                if (deadline > 0) {
                    long left = deadline - System.currentTimeMillis();
                    if (left <= 0) return false;
                    wait(left);
                } else {
                    wait();
                }
            }
            return true;
        }

        synchronized boolean markerFound() {
            return contentLength >= 0;
        }

        synchronized int exitCode() {
            try {
                return Integer.parseInt(code.toString().trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        /** The command's output: everything before the marker, cut to the limit. */
        synchronized String text() {
            byte[] bytes = content.toByteArray();
            long length = contentLength >= 0 ? contentLength : received;
            if (limit > 0) length = Math.min(length, limit);
            int n = (int) Math.min(bytes.length, length);
            return new String(bytes, 0, n, RootShell.UTF8);
        }

        synchronized boolean truncated() {
            long length = contentLength >= 0 ? contentLength : received;
            return limit > 0 && length > limit;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[8192];
            try {
                int n;
                while ((n = in.read(chunk)) != -1) {
                    consume(chunk, n);
                }
            } catch (IOException ignored) {
                // Stream closed when the shell was destroyed.
            } finally {
                synchronized (this) {
                    ended = true;
                    notifyAll();
                }
            }
        }

        private synchronized void consume(byte[] chunk, int n) {
            for (int i = 0; i < n; i++) {
                byte b = chunk[i];
                if (state == SCANNING) {
                    received++;
                    // Keep bytes up to the limit (plus room for a partial marker, cut in text()).
                    if (limit <= 0 || content.size() < limit + marker.length) {
                        content.write(b);
                    }
                    // The marker's first byte appears nowhere else in it, so restarting on a
                    // mismatch can't skip a real match.
                    if (b == marker[matched]) {
                        matched++;
                    } else {
                        matched = b == marker[0] ? 1 : 0;
                    }
                    if (matched == marker.length) {
                        contentLength = received - marker.length;
                        state = READING_CODE;
                    }
                } else if (state == READING_CODE) {
                    if (b == '\n') {
                        state = DONE;
                        notifyAll();
                    } else if (b != ':') {
                        code.append((char) b);
                    }
                }
                // IDLE or DONE: output outside a command is dropped.
            }
        }
    }
}
