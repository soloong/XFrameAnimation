// Modified for XFrameAnimation: relocated to the public runtime namespace.
package io.github.soloong.xframe.animation;


import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.FloatRange;
import androidx.annotation.IntRange;
import androidx.annotation.NonNull;

/**
 * Creates a lazy player with equal frame durations. Attach the returned drawable to the view before starting it.
 *
 * Original class credit: chaobin (2017).
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class AnimationBuilder {
    private int[] frames;
    private int duration = 1000 / 30;
    private int cacheSize = 0;
    private boolean oneShot = false;
    private float percent = 0.69f;

    /** Use one duration in milliseconds for every drawable resource. */
    public AnimationBuilder frames(@DrawableRes int[] frames, @IntRange(from = 1000 / 30) int
        duration) {
        this.frames = frames;
        this.duration = duration;
        return this;
    }

    /** Set a fixed limit on cached frames. */
    public AnimationBuilder cacheSize(@IntRange(from = 2) int size) {
        this.cacheSize = size;
        return this;
    }

    /** Derive cache capacity from the frame count unless a fixed limit is set. */
    public AnimationBuilder cachePercent(@FloatRange(from = 0.4, to = 1.0) float percent) {
        this.percent = percent;
        return this;
    }

    /** Play once when true, otherwise repeat. */
    public AnimationBuilder oneShot(boolean oneShot) {
        this.oneShot = oneShot;
        return this;
    }

    /** Use the view resources to construct a player. The caller sets the background and starts playback. */
    public LazyAnimationDrawable into(@NonNull View view) {
        if (cacheSize <= 0) {
            cacheSize = (int) (frames.length * percent);
        }

        LazyAnimationDrawable animation = new LazyAnimationDrawable(view.getResources());
        animation.setCacheSize(cacheSize);
        animation.setFrames(frames, duration);
        animation.setOneShot(oneShot);
        return animation;
    }
}
