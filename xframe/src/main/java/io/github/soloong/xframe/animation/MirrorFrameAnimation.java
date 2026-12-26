package io.github.soloong.xframe.animation;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Propagates updates from one animation to multiple views on the same display frame.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class MirrorFrameAnimation implements Drawable.Callback, Choreographer.FrameCallback {
    private final Drawable drawable;
    private final int drawableWidth;
    private final int drawableHeight;
    private List<WeakReference<AnimationDrawableWrapper>> drawableList = new ArrayList<>();
    private Choreographer choreographer;
    private Runnable scheduleTask;

    public MirrorFrameAnimation(Resources resources, int resId, boolean isLazyDrawableAnimation, int drawableWidth, int drawableHeight) {

        this.drawableWidth = drawableWidth;
        this.drawableHeight = drawableHeight;
        this.drawable = isLazyDrawableAnimation ? LazyAnimationDrawableInflater.getDrawable(resources, resId, null) : resources.getDrawable(resId);
        this.drawable.setBounds(0, 0, drawableWidth, drawableHeight);
        this.drawable.setCallback(this);
        this.choreographer = Choreographer.getInstance();
    }

    public MirrorFrameAnimation(LazyAnimationDrawable lazyAnimationDrawable, int drawableWidth, int drawableHeight) {

        this.drawableWidth = drawableWidth;
        this.drawableHeight = drawableHeight;
        this.drawable = lazyAnimationDrawable;
        this.drawable.setBounds(0, 0, drawableWidth, drawableHeight);
        this.drawable.setCallback(this);
        this.choreographer = Choreographer.getInstance();
    }

    public MirrorFrameAnimation(AnimationDrawable animationDrawable, int drawableWidth, int drawableHeight) {

        this.drawableWidth = drawableWidth;
        this.drawableHeight = drawableHeight;
        this.drawable = animationDrawable;
        this.drawable.setBounds(0, 0, drawableWidth, drawableHeight);
        this.drawable.setCallback(this);
        this.choreographer = Choreographer.getInstance();
    }

    public void start() {
        choreographer.removeFrameCallback(this);
        if (drawable instanceof AnimationDrawable) {
            ((AnimationDrawable) drawable).start();
        } else if (drawable instanceof LazyAnimationDrawable) {
            ((LazyAnimationDrawable) drawable).start();
        }
    }

    public void stop() {
        choreographer.removeFrameCallback(this);
        if (drawable instanceof AnimationDrawable) {
            ((AnimationDrawable) drawable).stop();
        } else if (drawable instanceof LazyAnimationDrawable) {
            ((LazyAnimationDrawable) drawable).stop();
        }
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
       syncDrawable(view,scaleToFit,false);
    }
    public void syncDrawable(View view, Matrix.ScaleToFit scaleToFit,boolean opposite) {
        if (!(drawable instanceof AnimationDrawable) && !(drawable instanceof LazyAnimationDrawable)) {
            if (view instanceof ImageView) {
                ((ImageView) view).setImageDrawable(drawable);
            } else {
                view.setBackground(drawable);
            }
            return;
        }

        AnimationDrawableWrapper wrapper = new AnimationDrawableWrapper(drawable,scaleToFit,opposite);
        drawableList.add(new WeakReference<>(wrapper));

        if (view instanceof ImageView) {
            ((ImageView) view).setImageDrawable(wrapper);
        } else {
            view.setBackground(wrapper);
        }
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        for (int i = 0; i < drawableList.size(); i++) {
            WeakReference<AnimationDrawableWrapper> reference = drawableList.get(i);
            AnimationDrawableWrapper wrapper = reference.get();
            if (wrapper == null) {
                return;
            }
            wrapper.invalidateSelf();
        }
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        this.scheduleTask = what;
        this.choreographer.postFrameCallbackDelayed(this, when - SystemClock.uptimeMillis());
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        this.scheduleTask = null;
        this.choreographer.removeFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (this.scheduleTask != null) {
            this.scheduleTask.run();
        }
    }

    @Nullable
    public MirrorFrameAnimation cloneDrawable(int drawableWidth,int drawableHeight) {
        Drawable newDrawable = drawable.getConstantState().newDrawable();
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
        private final RectF wrappedRect;
        private final RectF viewBounds;
        private final Matrix.ScaleToFit scaleToFit;
        private final boolean isAutoMirror;
        private int alpha = 255;
        private ColorFilter colorFilter;

        public AnimationDrawableWrapper(Drawable drawable, Matrix.ScaleToFit scaleToFit, boolean opposite) {
            this.animationDrawable = drawable;
            this.wrappedRect = new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
            this.viewBounds = new RectF();
            this.scaleToFit = scaleToFit;
            this.isAutoMirror = opposite;
        }

        @Override
        public void draw(Canvas canvas) {
            Drawable current = animationDrawable.getCurrent();
            if (current == null) {
                return;
            }
            current.setAlpha(this.alpha);
            current.setColorFilter(this.colorFilter);
            Rect drawableRect = current.getBounds();
            wrappedRect.set(drawableRect);
            viewBounds.set(getBounds());

            current.setAutoMirrored(isAutoMirror);

            matrix.reset();
            matrix.setRectToRect(wrappedRect, viewBounds, scaleToFit);
            int save = canvas.save();
            canvas.concat(matrix);
            current.draw(canvas);
            canvas.restoreToCount(save);

            current.setAlpha(255);
            current.setColorFilter(null);

        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
        }
        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            this.colorFilter = colorFilter;
        }
        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

    }
}
