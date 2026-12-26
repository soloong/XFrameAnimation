package io.github.soloong.xframe.animation;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;

/**
 * Exposes frame timing and playback state for both lazy and atlas players.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public abstract class XFrameDrawable extends Drawable implements Animatable {
    public abstract int getFrameCount();
    public abstract int getCurrentFrame();
    public abstract int getDuration(int index);
    public abstract long getDuration();
    public abstract boolean isOneShot();
}
