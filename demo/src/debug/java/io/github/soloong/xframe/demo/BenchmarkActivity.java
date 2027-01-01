package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.FrameMetrics;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;

import java.util.Locale;

import io.github.soloong.xframe.animation.AtlasAnimationDrawable;
import io.github.soloong.xframe.animation.LazyAnimationDrawable;
import io.github.soloong.xframe.animation.LazyAnimationDrawableInflater;
import io.github.soloong.xframe.animation.XFrameDrawable;

/** One fresh process per sample. See scripts/benchmark.py. */
public final class BenchmarkActivity extends Activity {
    private static final int WARM_UP_MS = 2000;
    private static final int SAMPLE_MS = 5000;
    private static final int MEMORY_INTERVAL_MS = 500;
    private static final int FRAME_METRICS_DRAIN_MS = 250;

    private ImageView view;
    private int lastFrame = -1;
    private int changes;
    private long sampleStartNs;
    private long sampleEndNs = Long.MAX_VALUE;
    private int measuredFrames;
    private int lateFrames;
    private int droppedReports;
    private Window.OnFrameMetricsAvailableListener listener;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new ImageView(this) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                Drawable d = getDrawable();
                if (d == null) return;
                int frame = currentFrame(d);
                if (frame != lastFrame) {
                    lastFrame = frame;
                    changes++;
                }
            }
        };
        setContentView(view, new ViewGroup.LayoutParams(256, 256));
        view.postDelayed(this::load, 1000);
    }

    private static int currentFrame(Drawable d) {
        if (d instanceof XFrameDrawable) return ((XFrameDrawable) d).getCurrentFrame();
        AnimationDrawable a = (AnimationDrawable) d;
        for (int i = 0; i < a.getNumberOfFrames(); i++) {
            if (a.getFrame(i) == a.getCurrent()) return i;
        }
        throw new IllegalStateException("Unknown frame");
    }

    private void load() {
        String player = getIntent().getStringExtra("player");
        long baseline = Debug.getPss();
        long start = System.nanoTime();
        Drawable d;
        if ("system".equals(player)) {
            d = getDrawable(R.drawable.orbit_lazy);
        } else {
            int id = "atlas".equals(player) ? R.drawable.orbit_atlas : R.drawable.orbit_lazy;
            d = LazyAnimationDrawableInflater.getDrawable(getResources(), id, null);
        }
        double loadMs = (System.nanoTime() - start) / 1e6;
        if (!("system".equals(player) && d instanceof AnimationDrawable
                || "lazy".equals(player) && d instanceof LazyAnimationDrawable
                || "atlas".equals(player) && d instanceof AtlasAnimationDrawable)) {
            throw new IllegalStateException("Unexpected player " + d);
        }
        view.setImageDrawable(d);
        Animatable animation = (Animatable) d;
        if (getIntent().getBooleanExtra("memory_only", false)) {
            logMemory(player, baseline, -1);
            animation.start();
            capturePlaybackMemory(player, baseline, animation, SystemClock.uptimeMillis(), 0);
            return;
        }
        animation.start();
        view.postDelayed(() -> {
            if (Build.VERSION.SDK_INT >= 31) {
                listener = this::recordFrame;
                getWindow().addOnFrameMetricsAvailableListener(listener, new Handler(getMainLooper()));
            }
            changes = 0;
            long cpu = Process.getElapsedCpuTime();
            sampleStartNs = System.nanoTime();
            view.postDelayed(() -> {
                sampleEndNs = System.nanoTime();
                long cpuMs = Process.getElapsedCpuTime() - cpu;
                int frameChanges = changes;
                if (!animation.isRunning() || frameChanges < 16) {
                    throw new IllegalStateException("Playback stalled");
                }
                double windowMs = (sampleEndNs - sampleStartNs) / 1e6;
                view.postDelayed(() -> {
                    stopFrameMetrics();
                    long delta = Debug.getPss() - baseline;
                    Log.i("XFrameBench", String.format(Locale.US, "%d %s %.3f %.3f %d %d %d %d %d %d",
                            getIntent().getIntExtra("trial", 0), player, loadMs, windowMs,
                            frameChanges, cpuMs, delta, measuredFrames, lateFrames, droppedReports));
                    animation.stop();
                    finish();
                }, FRAME_METRICS_DRAIN_MS);
            }, SAMPLE_MS);
        }, WARM_UP_MS);
    }

    private void capturePlaybackMemory(String player, long baseline, Animatable animation,
                                       long startMs, int offsetMs) {
        logMemory(player, baseline, SystemClock.uptimeMillis() - startMs);
        if (offsetMs == WARM_UP_MS + SAMPLE_MS) {
            if (!animation.isRunning() || changes < 16) throw new IllegalStateException("Playback stalled");
            animation.stop();
            finish();
            return;
        }
        int nextOffset = offsetMs + MEMORY_INTERVAL_MS;
        view.postDelayed(() -> capturePlaybackMemory(player, baseline, animation, startMs, nextOffset),
                Math.max(0, startMs + nextOffset - SystemClock.uptimeMillis()));
    }

    private void logMemory(String player, long baseline, long elapsedMs) {
        long pss = Debug.getPss();
        Log.i("XFrameBench", getIntent().getIntExtra("trial", 0) + " " + player
                + " memory " + elapsedMs + " " + baseline + " " + pss);
    }

    @android.annotation.TargetApi(31)
    private void recordFrame(Window window, FrameMetrics metrics, int dropped) {
        droppedReports += dropped;
        long vsync = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP);
        if (vsync < sampleStartNs || vsync >= sampleEndNs || metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1) {
            return;
        }
        long total = metrics.getMetric(FrameMetrics.TOTAL_DURATION);
        long deadline = metrics.getMetric(FrameMetrics.DEADLINE);
        if (total < 0 || deadline <= 0) return;
        measuredFrames++;
        if (total >= deadline) lateFrames++;
    }

    private void stopFrameMetrics() {
        if (listener != null) {
            getWindow().removeOnFrameMetricsAvailableListener(listener);
            listener = null;
        }
    }

    @Override protected void onDestroy() {
        stopFrameMetrics();
        super.onDestroy();
    }
}
