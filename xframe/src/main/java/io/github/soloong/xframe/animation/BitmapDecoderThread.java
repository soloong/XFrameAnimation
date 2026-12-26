package io.github.soloong.xframe.animation;

import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

/**
 * Supplies reusable Android worker loopers for background frame decoding.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public final class BitmapDecoderThread {
    private static final HandlerThread[] workers = new HandlerThread[3];
    private static int next;
    private static HandlerThread background;

    private BitmapDecoderThread() {}

    static HandlerThread start(String name, int priority) {
        HandlerThread worker = new HandlerThread(name, priority);
        worker.start();
        return worker;
    }

    public static synchronized Looper obtainLooper() {
        int index = next;
        next = (next + 1) % workers.length;
        if (workers[index] == null || !workers[index].isAlive()) {
            workers[index] = start("XFrameDecoder-" + index, Process.THREAD_PRIORITY_DEFAULT);
        }
        return workers[index].getLooper();
    }

    public static synchronized Looper getFogThreadLooper() {
        if (background == null || !background.isAlive()) {
            background = start("XFrameBackground", Process.THREAD_PRIORITY_BACKGROUND);
        }
        return background.getLooper();
    }
}
