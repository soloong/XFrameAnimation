package io.github.soloong.xframe.animation;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Propagates updates from one animation to multiple views on the same display frame.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class MirrorFrameAnimation implements Drawable.Callback, Choreographer.FrameCallback {
    private final Drawable drawable;
    private final List<WeakReference<AnimationDrawableWrapper>> drawableList = new ArrayList<>();
    private final Choreographer choreographer;
    private final Handler ownerHandler;
    private final Runnable invalidateViews = this::invalidateWrappers;
    private Runnable scheduleTask;

    public MirrorFrameAnimation(Resources resources, int resId, boolean isLazyDrawableAnimation,
                                int drawableWidth, int drawableHeight) {
        this(isLazyDrawableAnimation ? LazyAnimationDrawableInflater.getDrawable(resources, resId, null)
                : resources.getDrawable(resId), drawableWidth, drawableHeight);
    }

    public MirrorFrameAnimation(LazyAnimationDrawable lazyAnimationDrawable, int drawableWidth, int drawableHeight) {
        this((Drawable) lazyAnimationDrawable, drawableWidth, drawableHeight);
    }

    public MirrorFrameAnimation(AnimationDrawable animationDrawable, int drawableWidth, int drawableHeight) {
        this((Drawable) animationDrawable, drawableWidth, drawableHeight);
    }

    private MirrorFrameAnimation(Drawable drawable, int drawableWidth, int drawableHeight) {
        if (drawable == null) throw new IllegalArgumentException("Animation drawable could not be loaded");
        this.drawable = drawable;
        this.choreographer = Choreographer.getInstance();
        this.ownerHandler = new Handler(Looper.myLooper());
        drawable.setBounds(0, 0, drawableWidth, drawableHeight);
        drawable.setCallback(this);
    }

    public void start() {
        if (isRunning()) return;
        if (drawable instanceof AnimationDrawable) {
            ((AnimationDrawable) drawable).start();
        } else if (drawable instanceof LazyAnimationDrawable) {
            ((LazyAnimationDrawable) drawable).start();
        }
    }

    public void stop() {
        if (drawable instanceof AnimationDrawable) {
            ((AnimationDrawable) drawable).stop();
        } else if (drawable instanceof LazyAnimationDrawable) {
            ((LazyAnimationDrawable) drawable).stop();
        }
        scheduleTask = null;
        choreographer.removeFrameCallback(this);
        ownerHandler.removeCallbacks(invalidateViews);
    }

    /**
     * @return The number of frames in the animation
     */
    public int getNumberOfFrames() {
        if (drawable instanceof AnimationDrawable) {
            return ((AnimationDrawable) drawable).getNumberOfFrames();
        } else if (drawable instanceof LazyAnimationDrawable) {
            return ((LazyAnimationDrawable) drawable).getNumberOfFrames();
        }
        return 0;
    }

    /**
     * @return The Drawable at the specified frame index
     */
    public Drawable getFrame(int index) {
        if (drawable instanceof AnimationDrawable) {
            return ((AnimationDrawable) drawable).getFrame(index);
        } else if (drawable instanceof LazyAnimationDrawable) {
            return ((LazyAnimationDrawable) drawable).getDrawableOfFrame(index);
        }
        return drawable;
    }

    /**
     * @return The duration in milliseconds of the frame at the
     * specified index
     */
    public int getDuration(int index) {
        if (drawable instanceof AnimationDrawable) {
            return ((AnimationDrawable) drawable).getDuration(index);
        } else if (drawable instanceof LazyAnimationDrawable) {
            return ((LazyAnimationDrawable) drawable).getDuration(index);
        }
        return 0;
    }

    /**
     * @return True of the animation will play once, false otherwise
     */
    public boolean isOneShot() {
        if (drawable instanceof AnimationDrawable) {
            return ((AnimationDrawable) drawable).isOneShot();
        } else if (drawable instanceof LazyAnimationDrawable) {
            return ((LazyAnimationDrawable) drawable).isOneShot();
        }
        return true;
    }

    public boolean isRunning() {
        if (drawable instanceof AnimationDrawable) {
            return ((AnimationDrawable) drawable).isRunning();
        } else if (drawable instanceof LazyAnimationDrawable) {
            return ((LazyAnimationDrawable) drawable).isRunning();
        }
        return false;
    }

    public long getDuration(){
        long duration = 0;
        if (drawable instanceof AnimationDrawable) {
            AnimationDrawable animationDrawable = (AnimationDrawable) drawable;
            int numberOfFrames = animationDrawable.getNumberOfFrames();
            for (int i = 0; i < numberOfFrames; i++) {
                duration += animationDrawable.getDuration(i);
            }
        } else if (drawable instanceof LazyAnimationDrawable) {
            LazyAnimationDrawable animationDrawable = (LazyAnimationDrawable) drawable;
            int numberOfFrames = animationDrawable.getNumberOfFrames();
            for (int i = 0; i < numberOfFrames; i++) {
                duration += animationDrawable.getDuration(i);
            }
        }
        return duration;
    }

    public boolean isEndFrame() {
        if (drawable instanceof AnimationDrawable) {
            AnimationDrawable animationDrawable = (AnimationDrawable) drawable;
            int frameIndex = animationDrawable.getNumberOfFrames() - 1;
            return animationDrawable.isOneShot() && animationDrawable.getFrame(frameIndex) == animationDrawable.getCurrent();
        }
        if (drawable instanceof LazyAnimationDrawable) {
            LazyAnimationDrawable animationDrawable = (LazyAnimationDrawable) drawable;
            int frameIndex = animationDrawable.getNumberOfFrames() - 1;
            if (animationDrawable.isOneShot() && animationDrawable.getFrame(frameIndex) == animationDrawable.getCurrentFrame()) {
                return true;
            }
        }
        return false;
    }

    public boolean isEndAnimation() {
        if (isEndFrame()) {
            return true;
        }
        if (drawable instanceof LazyAnimationDrawable) {
            LazyAnimationDrawable animationDrawable = (LazyAnimationDrawable) drawable;
            if (animationDrawable.isLoopFinish()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sets whether the animation should play once or repeat.
     *
     * @param oneShot Pass true if the animation should only play once
     */
    public void setOneShot(boolean oneShot) {
        if (drawable instanceof AnimationDrawable) {
            ((AnimationDrawable) drawable).setOneShot(oneShot);
        } else if (drawable instanceof LazyAnimationDrawable) {
            ((LazyAnimationDrawable) drawable).setOneShot(oneShot);
        }
    }

    public void syncDrawable(View view, Matrix.ScaleToFit scaleToFit) {
        syncDrawable(view, scaleToFit, false);
    }

    /** Attach a View to shared playback. Pass opposite to flip its rendered frame horizontally. */
    public void syncDrawable(View view, Matrix.ScaleToFit scaleToFit, boolean opposite) {
        if (!(drawable instanceof AnimationDrawable) && !(drawable instanceof LazyAnimationDrawable)) {
            setViewDrawable(view, drawable);
            return;
        }
        AnimationDrawableWrapper wrapper = attachedWrapper(view);
        if (wrapper != null) {
            wrapper.updateTransform(scaleToFit, opposite);
            return;
        }
        wrapper = new AnimationDrawableWrapper(drawable, scaleToFit, opposite);
        drawableList.add(new WeakReference<>(wrapper));
        setViewDrawable(view, wrapper);
    }

    /** Detach this group's drawable from a View without stopping other Views. */
    public void unsyncDrawable(View view) {
        AnimationDrawableWrapper attached = attachedWrapper(view);
        if (attached == null) return;
        setViewDrawable(view, null);
        Iterator<WeakReference<AnimationDrawableWrapper>> wrappers = drawableList.iterator();
        while (wrappers.hasNext()) {
            AnimationDrawableWrapper wrapper = wrappers.next().get();
            if (wrapper == null || wrapper == attached) wrappers.remove();
        }
    }

    @Nullable
    private AnimationDrawableWrapper attachedWrapper(View view) {
        Drawable attached = view instanceof ImageView ? ((ImageView) view).getDrawable() : view.getBackground();
        if (!(attached instanceof AnimationDrawableWrapper)) return null;
        AnimationDrawableWrapper wrapper = (AnimationDrawableWrapper) attached;
        return wrapper.animationDrawable == drawable ? wrapper : null;
    }

    private static void setViewDrawable(View view, @Nullable Drawable candidate) {
        if (view instanceof ImageView) {
            ((ImageView) view).setImageDrawable(candidate);
        } else {
            view.setBackground(candidate);
        }
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        if (Looper.myLooper() == ownerHandler.getLooper()) {
            invalidateWrappers();
        } else {
            ownerHandler.removeCallbacks(invalidateViews);
            ownerHandler.post(invalidateViews);
        }
    }

    private void invalidateWrappers() {
        Iterator<WeakReference<AnimationDrawableWrapper>> wrappers = drawableList.iterator();
        while (wrappers.hasNext()) {
            AnimationDrawableWrapper wrapper = wrappers.next().get();
            if (wrapper == null || wrapper.getCallback() == null) {
                wrappers.remove();
            } else {
                wrapper.invalidateSelf();
            }
        }
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        choreographer.removeFrameCallback(this);
        scheduleTask = what;
        choreographer.postFrameCallbackDelayed(this, Math.max(0, when - SystemClock.uptimeMillis()));
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        if (scheduleTask == what) {
            scheduleTask = null;
            choreographer.removeFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        Runnable task = scheduleTask;
        scheduleTask = null;
        if (task != null) task.run();
    }

    @Nullable
    public MirrorFrameAnimation cloneDrawable(int drawableWidth, int drawableHeight) {
        Drawable.ConstantState state = drawable.getConstantState();
        if (state == null) return null;
        Drawable newDrawable = state.newDrawable();
        if(newDrawable instanceof LazyAnimationDrawable) {
            return new MirrorFrameAnimation((LazyAnimationDrawable) newDrawable, drawableWidth, drawableHeight);
        }else  if(newDrawable instanceof AnimationDrawable) {
            return new MirrorFrameAnimation((AnimationDrawable) newDrawable, drawableWidth, drawableHeight);
        }
        return null;
    }

    public static class AnimationDrawableWrapper extends Drawable {

        private final Drawable animationDrawable;
        private final Matrix matrix = new Matrix();
        private final RectF wrappedRect = new RectF();
        private final RectF viewBounds = new RectF();
        private final RectF renderedBounds = new RectF();
        private Matrix.ScaleToFit scaleToFit;
        private boolean opposite;
        private final Paint paint = new Paint();

        public AnimationDrawableWrapper(Drawable drawable, Matrix.ScaleToFit scaleToFit, boolean opposite) {
            this.animationDrawable = drawable;
            this.scaleToFit = scaleToFit;
            this.opposite = opposite;
        }

        private void updateTransform(Matrix.ScaleToFit scaleToFit, boolean opposite) {
            if (this.scaleToFit == scaleToFit && this.opposite == opposite) return;
            this.scaleToFit = scaleToFit;
            this.opposite = opposite;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Drawable current = animationDrawable.getCurrent();
            if (current == null || current.getBounds().isEmpty() || getBounds().isEmpty()) return;

            wrappedRect.set(current.getBounds());
            viewBounds.set(getBounds());
            matrix.setRectToRect(wrappedRect, viewBounds, scaleToFit);

            int save = canvas.save();
            try {
                if (paint.getAlpha() != 255 || paint.getColorFilter() != null) {
                    canvas.saveLayer(viewBounds, paint, Canvas.ALL_SAVE_FLAG);
                }
                if (opposite) {
                    matrix.mapRect(renderedBounds, wrappedRect);
                    canvas.scale(-1, 1, renderedBounds.centerX(), renderedBounds.centerY());
                }
                canvas.concat(matrix);
                current.draw(canvas);
            } finally {
                canvas.restoreToCount(save);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return paint.getAlpha();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

    }
}
