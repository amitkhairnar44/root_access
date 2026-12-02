package com.amitkhairnar.rootaccess;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.stericson.RootTools.RootTools;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.flutter.embedding.engine.plugins.FlutterPlugin;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.plugin.common.MethodChannel.MethodCallHandler;
import io.flutter.plugin.common.MethodChannel.Result;

/**
 * RootAccessPlugin
 *
 * <p>Root checks spawn a {@code su} process and can block for several seconds while the
 * superuser app shows its prompt, so they run on a background thread and the result is
 * posted back to the main thread.
 */
public class RootAccessPlugin implements FlutterPlugin, MethodCallHandler {

    private MethodChannel channel;
    private ExecutorService executor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onMethodCall(@NonNull MethodCall call, @NonNull Result result) {
        if (call.method.equals("isAccessGiven")) {
            executor.execute(() -> {
                boolean granted;
                try {
                    granted = RootTools.isAccessGiven();
                } catch (Exception e) {
                    granted = false;
                }
                final boolean value = granted;
                mainHandler.post(() -> result.success(value));
            });
        } else {
            result.notImplemented();
        }
    }

    @Override
    public void onAttachedToEngine(@NonNull FlutterPluginBinding flutterPluginBinding) {
        executor = Executors.newSingleThreadExecutor();
        channel = new MethodChannel(flutterPluginBinding.getBinaryMessenger(), "root_access");
        channel.setMethodCallHandler(this);
    }

    @Override
    public void onDetachedFromEngine(@NonNull FlutterPluginBinding binding) {
        channel.setMethodCallHandler(null);
        channel = null;
        executor.shutdown();
        executor = null;
    }
}
