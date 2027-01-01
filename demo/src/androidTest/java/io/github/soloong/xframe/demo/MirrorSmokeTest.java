package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import java.util.concurrent.atomic.AtomicReference;

import io.github.soloong.xframe.animation.MirrorFrameAnimation;

public final class MirrorSmokeTest extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle test = new Bundle();
        test.putString("id", "XFrameAnimation");
        test.putString("class", getClass().getName());
        test.putString("test", "sharedPlaybackSurvivesRepeatedStartAndDetach");
        test.putInt("current", 1);
        test.putInt("numtests", 1);
        sendStatus(1, test);
        Bundle result = new Bundle();
        try {
            verifyPlayback();
            sendStatus(0, test);
            result.putString("stream", "\nMirror start, detach and stop passed.\n");
            finish(Activity.RESULT_OK, result);
        } catch (RuntimeException | AssertionError failure) {
            test.putString("stack", android.util.Log.getStackTraceString(failure));
            sendStatus(-2, test);
            finish(Activity.RESULT_CANCELED, test);
        }
    }

    private void verifyPlayback() {
        MirrorFrameAnimation[] mirror = new MirrorFrameAnimation[1];
        TrackingView[] views = new TrackingView[2];
        onUi(() -> {
            AnimationDrawable frames = new AnimationDrawable();
            frames.addFrame(new ColorDrawable(Color.RED), 70);
            frames.addFrame(new ColorDrawable(Color.GREEN), 70);
            frames.addFrame(new ColorDrawable(Color.BLUE), 70);
            mirror[0] = new MirrorFrameAnimation(frames, 24, 24);
            views[0] = new TrackingView(getTargetContext());
            views[1] = new TrackingView(getTargetContext());
            mirror[0].syncDrawable(views[0], Matrix.ScaleToFit.CENTER);
            mirror[0].syncDrawable(views[1], Matrix.ScaleToFit.CENTER);
            Drawable badge = views[1].getBackground();
            badge.setAlpha(150);
            mirror[0].syncDrawable(views[1], Matrix.ScaleToFit.START, true);
            check(badge == views[1].getBackground() && badge.getAlpha() == 150,
                    "Reconfiguring a View replaced its wrapper or lost its alpha");
            check(views[0].getBackground().getAlpha() == 255, "Badge alpha changed another View");
            mirror[0].start();
            mirror[0].start();
            views[0].invalidations = views[1].invalidations = 0;
        });

        awaitInvalidations(views[1], 2);
        onUi(() -> {
            check(views[0].invalidations == views[1].invalidations, "Views missed different frame updates");
            mirror[0].unsyncDrawable(views[0]);
            check(views[0].getBackground() == null, "Detached View kept its wrapper");
            views[0].invalidations = views[1].invalidations = 0;
        });

        awaitInvalidations(views[1], 2);
        onUi(() -> {
            check(views[0].invalidations == 0, "Detached View received frame updates");
            mirror[0].stop();
            views[1].invalidations = 0;
        });
        SystemClock.sleep(200);
        onUi(() -> {
            check(views[1].invalidations == 0, "Stopped animation kept refreshing");
            mirror[0].unsyncDrawable(views[1]);
        });
    }

    private static void awaitInvalidations(TrackingView view, int expected) {
        long timeout = SystemClock.uptimeMillis() + 3000;
        while (view.invalidations < expected && SystemClock.uptimeMillis() < timeout) {
            SystemClock.sleep(25);
        }
        check(view.invalidations >= expected, "Frame updates stalled");
    }

    private void onUi(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                action.run();
            } catch (RuntimeException | AssertionError error) {
                failure.set(error);
            }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class TrackingView extends View {
        volatile int invalidations;

        TrackingView(Context context) {
            super(context);
        }

        @Override public void invalidateDrawable(Drawable drawable) {
            invalidations++;
            super.invalidateDrawable(drawable);
        }
    }
}
