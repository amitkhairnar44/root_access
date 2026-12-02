package com.amitkhairnar.rootaccess;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * A command running through {@code su} whose output is delivered line by line while it runs,
 * for long-running commands such as {@code logcat} or a large {@code find}.
 *
 * <p>Lines are batched per read, so a burst of output costs one callback, not one per line.
 */
final class RootProcess {

    /** Receives output and the exit code. Called from background threads. */
    interface Listener {
        /** {@code stream} is "stdout" or "stderr"; lines have no trailing newline. */
        void onLines(String stream, List<String> lines);

        /** Called once, after every line of both streams was delivered. */
        void onExit(int exitCode);
    }

    private static final long STREAM_DRAIN_MS = 2000;

    private final Process process;

    private RootProcess(Process process) {
        this.process = process;
    }

    /**
     * Starts {@code command} in a root shell. Throws IOException when {@code su} can't be started,
     * which usually means the device isn't rooted.
     */
    static RootProcess start(String suBinary, String command, final Listener listener)
            throws IOException {
        final Process process = new ProcessBuilder(suBinary).start();
        OutputStream stdin = process.getOutputStream();
        try {
            stdin.write(command.getBytes(RootShell.UTF8));
            stdin.write('\n');
            stdin.flush();
        } catch (IOException ignored) {
            // su exited before reading stdin, e.g. access was denied. The exit code says why.
        } finally {
            try {
                stdin.close();
            } catch (IOException ignored) {
            }
        }

        final LineReader out = new LineReader(process.getInputStream(), "stdout", listener);
        final LineReader err = new LineReader(process.getErrorStream(), "stderr", listener);
        out.start();
        err.start();

        Thread waiter = new Thread(new Runnable() {
            @Override
            public void run() {
                int exitCode;
                try {
                    exitCode = process.waitFor();
                    // A background child can keep the pipes open, so don't wait forever.
                    long drainDeadline = System.currentTimeMillis() + STREAM_DRAIN_MS;
                    out.join(STREAM_DRAIN_MS);
                    err.join(Math.max(1, drainDeadline - System.currentTimeMillis()));
                } catch (InterruptedException e) {
                    process.destroy();
                    exitCode = -1;
                }
                listener.onExit(exitCode);
            }
        }, "root_access-process");
        waiter.setDaemon(true);
        waiter.start();
        return new RootProcess(process);
    }

    /**
     * Stops the root shell. Best effort: {@code su} usually passes the signal on, but a child
     * process that detached from the shell can keep running.
     */
    void kill() {
        process.destroy();
    }

    /** Reads a stream on its own thread and hands complete lines to the listener. */
    private static final class LineReader extends Thread {
        private final InputStream in;
        private final String stream;
        private final Listener listener;

        LineReader(InputStream in, String stream, Listener listener) {
            super("root_access-lines");
            setDaemon(true);
            this.in = in;
            this.stream = stream;
            this.listener = listener;
        }

        @Override
        public void run() {
            Reader reader = new InputStreamReader(in, RootShell.UTF8);
            char[] chunk = new char[8192];
            StringBuilder pending = new StringBuilder();
            try {
                int n;
                while ((n = reader.read(chunk)) != -1) {
                    pending.append(chunk, 0, n);
                    List<String> lines = new ArrayList<>();
                    int start = 0;
                    for (int i = 0; i < pending.length(); i++) {
                        if (pending.charAt(i) == '\n') {
                            lines.add(stripCr(pending.substring(start, i)));
                            start = i + 1;
                        }
                    }
                    pending.delete(0, start);
                    if (!lines.isEmpty()) listener.onLines(stream, lines);
                }
            } catch (IOException ignored) {
                // Stream closed when the process was killed.
            } finally {
                if (pending.length() > 0) {
                    List<String> last = new ArrayList<>();
                    last.add(stripCr(pending.toString()));
                    listener.onLines(stream, last);
                }
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }

        private static String stripCr(String line) {
            return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
        }
    }
}
