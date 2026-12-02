package com.amitkhairnar.rootaccess;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import io.flutter.embedding.engine.plugins.FlutterPlugin;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.plugin.common.MethodChannel.MethodCallHandler;
import io.flutter.plugin.common.MethodChannel.Result;

/**
 * RootAccessPlugin
 */
public class RootAccessPlugin implements FlutterPlugin, MethodCallHandler {

    /** Long enough for the user to answer the superuser prompt. */
    private static final long ACCESS_CHECK_TIMEOUT_MS = 30000;

    private MethodChannel channel;
    private ExecutorService executor;
    private Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RootShell rootShell = new RootShell();
    private final AtomicInteger nextSessionId = new AtomicInteger(1);
    private final Map<Integer, RootSession> sessions = new ConcurrentHashMap<>();
    private final Map<Integer, RootProcess> processes = new ConcurrentHashMap<>();

    @Override
    public void onMethodCall(@NonNull MethodCall call, @NonNull Result result) {
        switch (call.method) {
            case "isAccessGiven":
                isAccessGiven(result);
                break;
            case "requestRoot":
                requestRoot(call, result);
                break;
            case "runAsRoot":
                runAsRoot(call, result);
                break;
            case "isRooted":
                isRooted(result);
                break;
            case "openSession":
                openSession(call, result);
                break;
            case "sessionRun":
                sessionRun(call, result);
                break;
            case "closeSession":
                closeSession(call, result);
                break;
            case "startProcess":
                startProcess(call, result);
                break;
            case "killProcess":
                killProcess(call, result);
                break;
            default:
                result.notImplemented();
        }
    }

    private void isAccessGiven(@NonNull final Result result) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                final boolean granted = rootShell.isAccessGiven(ACCESS_CHECK_TIMEOUT_MS);
                postSuccess(result, granted);
            }
        });
    }

    private void requestRoot(@NonNull MethodCall call, @NonNull final Result result) {
        long timeoutArg = longArg(call, "timeoutMs");
        final long timeoutMs = timeoutArg > 0 ? timeoutArg : ACCESS_CHECK_TIMEOUT_MS;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                postSuccess(result, rootShell.requestAccess(timeoutMs));
            }
        });
    }

    private void runAsRoot(@NonNull MethodCall call, @NonNull final Result result) {
        final String command = call.argument("command");
        if (command == null) {
            result.error("INVALID_ARGUMENT", "command must not be null", null);
            return;
        }
        final long timeoutMs = longArg(call, "timeoutMs");
        final int maxOutputBytes = (int) longArg(call, "maxOutputBytes");

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    postSuccess(result, toMap(rootShell.run(command, timeoutMs, maxOutputBytes)));
                } catch (IOException e) {
                    postError(result, "ROOT_UNAVAILABLE", "Could not start su: " + e.getMessage());
                } catch (RootShell.TimeoutException e) {
                    postError(result, "TIMEOUT", e.getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    postError(result, "INTERRUPTED", "Root command was interrupted");
                }
            }
        });
    }

    /** Runs the prompt-free root checks in {@link RootDetector}; never starts su. */
    private void isRooted(@NonNull final Result result) {
        final RootDetector detector = new RootDetector(context);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    postSuccess(result, detector.detect());
                } catch (Exception e) {
                    postError(result, "ROOT_DETECTION_FAILED", e.getMessage());
                }
            }
        });
    }

    /**
     * Starts a persistent root shell and checks that it really is root by running {@code id -u}.
     * Replies with the session id.
     */
    private void openSession(@NonNull MethodCall call, @NonNull final Result result) {
        long timeoutArg = longArg(call, "timeoutMs");
        final long timeoutMs = timeoutArg > 0 ? timeoutArg : ACCESS_CHECK_TIMEOUT_MS;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                RootSession session;
                try {
                    session = RootSession.open(rootShell.suBinary());
                } catch (IOException e) {
                    postError(result, "ROOT_UNAVAILABLE", "Could not start su: " + e.getMessage());
                    return;
                }
                try {
                    RootShell.CommandResult check = session.run("id -u", timeoutMs, 0);
                    if (check.exitCode != 0 || !"0".equals(check.stdout.trim())) {
                        session.close();
                        postError(result, "ROOT_DENIED", "Root access was not granted");
                        return;
                    }
                } catch (RootShell.TimeoutException e) {
                    session.close();
                    postError(result, "TIMEOUT", "No answer to the root request in time");
                    return;
                } catch (RootSession.ClosedException e) {
                    postError(result, "ROOT_DENIED", "Root access was not granted");
                    return;
                } catch (IOException e) {
                    session.close();
                    postError(result, "ROOT_UNAVAILABLE", e.getMessage());
                    return;
                } catch (InterruptedException e) {
                    session.close();
                    Thread.currentThread().interrupt();
                    postError(result, "INTERRUPTED", "Opening the root session was interrupted");
                    return;
                }
                int id = nextSessionId.getAndIncrement();
                sessions.put(id, session);
                postSuccess(result, id);
            }
        });
    }

    private void sessionRun(@NonNull MethodCall call, @NonNull final Result result) {
        final Integer id = call.argument("sessionId");
        final String command = call.argument("command");
        final RootSession session = id == null ? null : sessions.get(id);
        if (session == null) {
            result.error("SESSION_CLOSED", "Root session is closed", null);
            return;
        }
        if (command == null) {
            result.error("INVALID_ARGUMENT", "command must not be null", null);
            return;
        }
        final long timeoutMs = longArg(call, "timeoutMs");
        final int maxOutputBytes = (int) longArg(call, "maxOutputBytes");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RootShell.CommandResult r = session.run(command, timeoutMs, maxOutputBytes);
                    Map<String, Object> map = toMap(r);
                    map.put("sessionClosed", session.isClosed());
                    if (session.isClosed()) sessions.remove(id);
                    postSuccess(result, map);
                } catch (RootSession.ClosedException e) {
                    sessions.remove(id);
                    postError(result, "SESSION_CLOSED", e.getMessage());
                } catch (RootShell.TimeoutException e) {
                    sessions.remove(id);
                    postError(result, "TIMEOUT", e.getMessage() + "; the session was closed");
                } catch (IOException e) {
                    sessions.remove(id);
                    session.close();
                    postError(result, "SESSION_CLOSED", e.getMessage());
                } catch (InterruptedException e) {
                    sessions.remove(id);
                    Thread.currentThread().interrupt();
                    postError(result, "INTERRUPTED", "Root command was interrupted");
                }
            }
        });
    }

    private void closeSession(@NonNull MethodCall call, @NonNull Result result) {
        Integer id = call.argument("sessionId");
        RootSession session = id == null ? null : sessions.remove(id);
        if (session != null) session.close();
        result.success(null);
    }

    /**
     * Starts a command whose output is sent back as it arrives, through "processOutput" and
     * "processExit" calls on the channel. Dart picks the id so it can listen before output starts.
     */
    private void startProcess(@NonNull MethodCall call, @NonNull final Result result) {
        final Integer id = call.argument("processId");
        final String command = call.argument("command");
        if (id == null || command == null) {
            result.error("INVALID_ARGUMENT", "processId and command must not be null", null);
            return;
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RootProcess process = RootProcess.start(rootShell.suBinary(), command,
                            new RootProcess.Listener() {
                                @Override
                                public void onLines(String stream, List<String> lines) {
                                    Map<String, Object> args = new HashMap<>();
                                    args.put("processId", id);
                                    args.put("stream", stream);
                                    args.put("lines", lines);
                                    invokeDart("processOutput", args);
                                }

                                @Override
                                public void onExit(int exitCode) {
                                    processes.remove(id);
                                    Map<String, Object> args = new HashMap<>();
                                    args.put("processId", id);
                                    args.put("exitCode", exitCode);
                                    invokeDart("processExit", args);
                                }
                            });
                    processes.put(id, process);
                    postSuccess(result, null);
                } catch (IOException e) {
                    postError(result, "ROOT_UNAVAILABLE", "Could not start su: " + e.getMessage());
                }
            }
        });
    }

    private void killProcess(@NonNull MethodCall call, @NonNull Result result) {
        Integer id = call.argument("processId");
        RootProcess process = id == null ? null : processes.get(id);
        if (process != null) process.kill();
        result.success(null);
    }

    private static Map<String, Object> toMap(RootShell.CommandResult r) {
        Map<String, Object> map = new HashMap<>();
        map.put("exitCode", r.exitCode);
        map.put("stdout", r.stdout);
        map.put("stderr", r.stderr);
        map.put("truncated", r.truncated);
        return map;
    }

    private static long longArg(MethodCall call, String name) {
        Number value = call.argument(name);
        return value == null ? 0 : value.longValue();
    }

    private void invokeDart(final String method, final Object args) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                MethodChannel c = channel;
                if (c != null) c.invokeMethod(method, args);
            }
        });
    }

    private void postSuccess(final Result result, final Object value) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                result.success(value);
            }
        });
    }

    private void postError(final Result result, final String code, final String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                result.error(code, message, null);
            }
        });
    }

    @Override
    public void onAttachedToEngine(@NonNull FlutterPluginBinding flutterPluginBinding) {
        executor = Executors.newCachedThreadPool();
        context = flutterPluginBinding.getApplicationContext();
        channel = new MethodChannel(flutterPluginBinding.getBinaryMessenger(), "root_access");
        channel.setMethodCallHandler(this);
    }

    @Override
    public void onDetachedFromEngine(@NonNull FlutterPluginBinding binding) {
        channel.setMethodCallHandler(null);
        channel = null;
        for (RootSession session : sessions.values()) session.close();
        sessions.clear();
        for (RootProcess process : processes.values()) process.kill();
        processes.clear();
        // Interrupts running commands; RootShell destroys their su processes.
        executor.shutdownNow();
        context = null;
    }
}
