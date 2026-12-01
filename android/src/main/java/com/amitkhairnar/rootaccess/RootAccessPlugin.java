package com.amitkhairnar.rootaccess;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    @Override
    public void onMethodCall(@NonNull MethodCall call, @NonNull Result result) {
        switch (call.method) {
            case "isAccessGiven":
                isAccessGiven(result);
                break;
            case "runAsRoot":
                runAsRoot(call, result);
                break;
            case "isRooted":
                isRooted(result);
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

    private void runAsRoot(@NonNull MethodCall call, @NonNull final Result result) {
        final String command = call.argument("command");
        if (command == null) {
            result.error("INVALID_ARGUMENT", "command must not be null", null);
            return;
        }
        Number timeoutArg = call.argument("timeoutMs");
        final long timeoutMs = timeoutArg == null ? 0 : timeoutArg.longValue();

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RootShell.CommandResult r = rootShell.run(command, timeoutMs);
                    Map<String, Object> map = new HashMap<>();
                    map.put("exitCode", r.exitCode);
                    map.put("stdout", r.stdout);
                    map.put("stderr", r.stderr);
                    postSuccess(result, map);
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
        // Interrupts running commands; RootShell destroys their su processes.
        executor.shutdownNow();
        context = null;
    }
}
