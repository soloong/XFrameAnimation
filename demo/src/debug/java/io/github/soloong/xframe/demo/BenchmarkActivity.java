package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;

import java.util.Locale;

import io.github.soloong.xframe.animation.AtlasAnimationDrawable;
import io.github.soloong.xframe.animation.LazyAnimationDrawable;
import io.github.soloong.xframe.animation.LazyAnimationDrawableInflater;
import io.github.soloong.xframe.animation.XFrameDrawable;

/** One fresh process per sample. See scripts/benchmark.py. */
public final class BenchmarkActivity extends Activity {
    private ImageView view;
    private int lastFrame = -1;
    private int changes;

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
        int size = getIntent().getIntExtra("size", 256);
        setContentView(view, new ViewGroup.LayoutParams(size, size));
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
        String asset = getIntent().getStringExtra("asset");
        long baseline = Debug.getPss();
        long start = System.nanoTime();
        Drawable d;
        if (asset != null) {
            AtlasAnimationDrawable.Sheet sheet = new AtlasAnimationDrawable.Sheet(getAssets(), asset);
            if (sheet.getFrameCount() != getIntent().getIntExtra("size", 256) / 16) {
                throw new IllegalStateException("Unexpected benchmark asset " + asset);
            }
            d = sheet.newDrawable();
        } else if ("system".equals(player)) {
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
        animation.start();
        view.postDelayed(() -> {
            changes = 0;
            long cpu = Process.getElapsedCpuTime();
            long time = SystemClock.uptimeMillis();
            view.postDelayed(() -> {
                double seconds = (SystemClock.uptimeMillis() - time) / 1000.0;
                long cpuMs = Process.getElapsedCpuTime() - cpu;
                long delta = Debug.getPss() - baseline;
                if (!animation.isRunning() || changes < 16) {
                    throw new IllegalStateException("Playback stalled");
                }
                Log.i("XFrameBench", String.format(Locale.US, "%d %s %.3f %.2f %.2f %d",
                        getIntent().getIntExtra("trial", 0), player, loadMs,
                        changes / seconds, cpuMs / seconds, delta));
                animation.stop();
                finish();
            }, 5000);
        }, 2000);
    }
}
