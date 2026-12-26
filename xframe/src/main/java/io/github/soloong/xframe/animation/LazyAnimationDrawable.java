package io.github.soloong.xframe.animation;


import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Process;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;

import android.os.HandlerThread;

/**
 * Decodes frames on demand and reuses bitmap storage. Use a separate player for each active view.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class LazyAnimationDrawable extends XFrameDrawable implements Runnable, Handler.Callback {

    private final ArrayList<AnimationFrame> mFrames = new ArrayList<AnimationFrame>();
    private Handler mTaskHandler;
    private int mCurrentFrame = 0;
    private boolean mRunning;
    private volatile boolean mAnimating;
    private boolean mOneShot;
    private Resources mResource;
    private static final String TAG = "LazyAnimationDrawable";
    /**
     * we use the first bitmap's width & height
     */
    private int mBitmapWidth = -1;
    private int mBitmapHeight = -1;

    private long mAnimationDuration;

    private Rect srcBitmapBounds = new Rect();

    private Bitmap mCurrentBitmap;

    private boolean isFitXY = true;

    private boolean decodeForFixedSize;
    private int fixedMinimumWidth = - 1;
    private int fixedMinimumHeight = -1;

    private int maxCacheSize;

    private final Matrix matrix = new Matrix();


    int loopMaxCount = 0;
    int currentLoop = 0;

    private static final int MAX_BITMAP_SIZE = 100 * 1024 * 1024; // 100 MB

    private final boolean isLoggable = false;
    static final HandlerThread sHandlerLooper = BitmapDecoderThread.start("DecodeBitmapExecutor",
            Build.VERSION.SDK_INT >= 28 ? Process.THREAD_PRIORITY_VIDEO : Process.THREAD_PRIORITY_DEFAULT);

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private static final int MSG_BITMAP_RECYCLE = 01;
    private static final int MSG_BITMAP_EVICT = 02;
    private static final int MSG_SET_CACHE_SIZE = 03;

    private final SparseArray<BitmapFactory.Options> resourceOptions = new SparseArray<>();
    private final SparseIntArray decodedFrameBytes = new SparseIntArray();

    // The linked list supports both stack and queue access.
    private LinkedList<Bitmap> inBitmapPool = new LinkedList<>();

    static final ThreadLocal<TypedValue> sTypedValue = new ThreadLocal<TypedValue>() {
        protected TypedValue initialValue() {
            return new TypedValue();
        }
    };
    private Rect suggestedBounds = null;
    private boolean filterBitmap;
    private Paint mPaint;
    private int stepFrame = 1;
    private boolean drawWithAdviceBound = false;

    /**
     * strong reference for cache
     */
    private PreloadCache<Integer, Bitmap> sharedCache = new PreloadCache<Integer, Bitmap>(3) {


        /**
         * avoid permanent bitmap cache
         */
        @Override
        protected void entryRemoved(boolean evicted, Integer key, Bitmap oldValue, Bitmap newValue) {
            if (oldValue != null
                    && oldValue != newValue
                    && oldValue != mCurrentBitmap
                    && !oldValue.isRecycled()) {
                Message.obtain(mTaskHandler, MSG_BITMAP_EVICT,oldValue).sendToTarget();
                if (isLoggable) {
                    Log.d(TAG, "recycler bitmap : " + key);
                }
            }
        }

    };
    private static int[] AnimationDrawable = {
            android.R.attr.visible,
            android.R.attr.oneshot
    };

    private static final int AnimationDrawable_visible = 0;
    private static final int AnimationDrawable_oneshot = 1;

    private static int[] AnimationDrawableItem = {
            android.R.attr.duration,
            android.R.attr.drawable
    };
    private static final int AnimationDrawableItem_duration = 0;
    private static final int AnimationDrawableItem_drawable = 1;
    private boolean isAutoMirror = false;

    public LazyAnimationDrawable(Resources resources) {
        this(resources, false);
    }

    public LazyAnimationDrawable(Resources resources, boolean isAsyncDecoder) {
        this.mResource = resources;
        this.mTaskHandler = new Handler(sHandlerLooper.getLooper(),this);
    }
    public LazyAnimationDrawable(Resources resources, Looper looper) {
        if(looper == null){
            looper = sHandlerLooper.getLooper();
        }
        this.mResource = resources;
        this.mTaskHandler = new Handler(looper,this);
    }

    public void setAutoMirrored(boolean isAutoMirror){
        this.isAutoMirror = isAutoMirror;
    }

    public LazyAnimationDrawable(LazyAnimationDrawable drawable) {
        mOneShot = drawable.mOneShot;
        mResource = drawable.mResource;
        mAnimationDuration = drawable.mAnimationDuration;
        mBitmapWidth = drawable.mBitmapWidth;
        mBitmapHeight = drawable.mBitmapHeight;
        isFitXY = drawable.isFitXY;
        loopMaxCount = drawable.loopMaxCount;
        drawWithAdviceBound = drawable.drawWithAdviceBound;
        suggestedBounds = drawable.suggestedBounds;
        mTaskHandler = new Handler(drawable.mTaskHandler.getLooper(),this);
        mFrames.addAll((Collection<? extends AnimationFrame>) drawable.mFrames.clone());
    }

    public int getFrameCount() {
        return mFrames.size();
    }

    /**
     * should be at least 2 for bitmap decode reuse
     *
     * @param maxCachedBitmapCount
     */
    public void setCacheSize(int maxCachedBitmapCount) {
        if(isLoggable) {
            Log.i(TAG, "max cache count = " + maxCachedBitmapCount);
        }
        maxCacheSize = Math.max(maxCachedBitmapCount, 2);
        Message.obtain(mTaskHandler, MSG_SET_CACHE_SIZE,maxCacheSize,0).sendToTarget();
    }

    public int getCacheSize() {
        return maxCacheSize;
    }

    /**
     * Starts the animation
     */
    public void start() {
        if (mFrames.isEmpty()) return;
        mAnimating = true;
        if (!isRunning()) {
            setFrame(0, false, true);
        }
    }

    public boolean isAnimating(){
        return mAnimating;
    }
    /**
     * Stops the animation
     */
    public void stop() {
        mAnimating = false;
        currentLoop = loopMaxCount;
        evictAllCache();
        if (isRunning()) {
            unscheduleSelf(this);
        }
        if (mTaskHandler != null) {
            mTaskHandler.removeCallbacksAndMessages(null);
        }
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Bitmap bitmap = mCurrentBitmap;
        if (bitmap != null && !bitmap.isRecycled()) {
            if(MAX_BITMAP_SIZE / 10 <  bitmap.getByteCount()) {
                // Skip oversized bitmaps before submitting them to the canvas.
                //fix: android.view.DisplayListCanvas#throwIfCannotDraw
                return;
            }
            Paint paint = getPaint();
            srcBitmapBounds.left = 0;
            srcBitmapBounds.top = 0;
            srcBitmapBounds.bottom = bitmap.getHeight();
            srcBitmapBounds.right = bitmap.getWidth();
            Rect bounds = selectBounds();

            if(isAutoMirror){
                matrix.reset();
                matrix.postScale(-(bounds.width()*1F / (srcBitmapBounds.width()+0.5f)),bounds.height()*1f/(srcBitmapBounds.height()+0.5f));
                matrix.postTranslate(bounds.width(),0);
                canvas.drawBitmap(bitmap,matrix,paint);
            }else {
                canvas.drawBitmap(bitmap, srcBitmapBounds, bounds, paint);
            }
        }
    }

    private Rect selectBounds() {
         if(!isFitXY){
             return srcBitmapBounds;
         }
         Rect bounds = null;
         if(drawWithAdviceBound){
              bounds = getSuggestedBounds();
         }
         if(bounds == null){
             bounds = getBounds();
         }
         return bounds;
    }

    private Paint getPaint() {
        return this.mPaint;
    }

    private void computeBitmapSize(Bitmap bitmap) {
        if (bitmap != null) {
            mBitmapWidth = bitmap.getWidth();
            mBitmapHeight = bitmap.getHeight();
        } else {
            mBitmapWidth = mBitmapHeight = -1;
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return mBitmapWidth;
    }

    @Override
    public int getIntrinsicHeight() {
        return mBitmapHeight;
    }

    @Deprecated
    @Override
    public void setAlpha(int alpha) {
        Log.e(TAG, "setAlpha not supported @" + getClass().getSimpleName());
    }

    @Deprecated
    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        Log.e(TAG, "setColorFilter not supported @" + getClass().getSimpleName());
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }

    @Override
    public boolean isRunning() {
        return mRunning;
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        final boolean changed = super.setVisible(visible, restart);
        if (visible) {
            if (restart || changed) {
                boolean startFromZero = restart || !mRunning ||
                        mCurrentFrame >= mFrames.size();
                setFrame(startFromZero ? 0 : mCurrentFrame, true, mAnimating);
            }
        } else {
            if(isLoggable) {
                Log.i(TAG, "setVisible false: unscheduleSelf");
            }
            unscheduleSelf(this);
        }
        return changed;
    }

    @Override
    public void run() {
        Callback callback = getCallback();
        boolean show = callback != null && isVisible();
        if (show && (callback instanceof View)) {
            show = show && ((View) callback).isShown();
        }
        if (show) {
            nextFrame(false);
        } else {
            emptyFrame();
        }
    }

    private void inflateFirst() {
        if (mFrames.size() > 0) {
            AnimationFrame frame = mFrames.get(0);
            String filePath = frame.filePath;

            Bitmap bitmap = null;
            try {
                if(TextUtils.isEmpty(filePath)) {
                    bitmap = decodeBitmap(mResource, frame.getResourceId(), 0, 0, false);
                }else{
                    bitmap = decodeBitmap(mResource, frame.getResourceId(),filePath, 0, 0, false);
                }
            }catch (OutOfMemoryError ignore){
                System.gc();
                try {
                    if(TextUtils.isEmpty(filePath)) {
                        bitmap = decodeBitmap(mResource, frame.getResourceId(), 0, 0, false);
                    }else{
                        bitmap = decodeBitmap(mResource, frame.getResourceId(),filePath, 0, 0, false);
                    }
                }catch (Throwable e){
                    e.printStackTrace();
                }
            }
            if (bitmap != null) {
                computeBitmapSize(bitmap);
                invalidateSelf();
            }
        }
    }


    private Bitmap decodeBitmap(Resources res, int resId, int reqWidth, int reqHeight, boolean isInBitmap) {
        return decodeBitmap(res, resId, null, reqWidth, reqHeight, isInBitmap);
    }

    private Bitmap decodeBitmap(Resources res, int resId, String resourcePath, int reqWidth, int reqHeight,
                                boolean isInBitmap) {
        BitmapFactory.Options options = resourceOptions.get(resId);
        TypedValue value = sTypedValue.get();

        if (options == null) {
            options = new BitmapFactory.Options();
            if (reqWidth > 0 && reqHeight > 0) {
                options.inJustDecodeBounds = true; // Read the bounds without allocating pixel storage.
                decodeFrame(res, value, resId, resourcePath, options);
                options.inSampleSize = BitmapUtils.calculateInSampleSize(options, reqWidth, reqHeight); // Choose a power-of-two sample size.
                // Keep file density scaling separate from the resource sizing policy.
                if (resourcePath == null && decodeForFixedSize && options.outWidth > 0 && options.outHeight > 0) {
                    // Avoid enlarging small frames on high-density displays.
                    int w = options.outWidth / options.inSampleSize;
                    int h = options.outHeight / options.inSampleSize;
                    boolean byWidth = (long) reqWidth * h >= (long) reqHeight * w;
                    int source = byWidth ? w : h;
                    int target = Math.min(source, byWidth ? reqWidth : reqHeight);
                    if (options.inDensity <= 0 || options.inTargetDensity <= 0
                            || (long) target * options.inDensity < (long) source * options.inTargetDensity) {
                        options.inDensity = source;
                        options.inTargetDensity = target;
                    }
                }
                options.inJustDecodeBounds = false;
                resourceOptions.put(resId, options);
            }
        }

        // Use measured allocation sizes when selecting reusable bitmaps.
        int requiredBytes = decodedFrameBytes.get(resId);
        Bitmap reuse = isInBitmap ? obtainBitmap(reqWidth, reqHeight, options, requiredBytes) : null;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        options.inMutable = true;
        options.inBitmap = reuse;
        Bitmap src;
        try {
            src = decodeFrame(res, value, resId, resourcePath, options);
        } finally {
            options.inBitmap = null;
        }
        if (src == null && reuse != null) {
            // Retry without inBitmap when the platform rejects the candidate.
            src = decodeFrame(res, value, resId, resourcePath, options);
        }
        if (src != null && isInBitmap) {
            decodedFrameBytes.put(resId, src.getByteCount());
        }
        return src;
    }

    private static Bitmap decodeFrame(Resources res, TypedValue value, int resId, String resourcePath,
                                      BitmapFactory.Options options) {
        return resourcePath == null
                ? BitmapUtils.decodeBitmapResource(res, value, resId, options)
                : BitmapUtils.decodeBitmapFromFile(res, value, resourcePath, options);
    }

    private Bitmap obtainBitmap(int reqWidth, int reqHeight, BitmapFactory.Options options, int decodedBytes) {
        if (reqHeight < 0 || reqWidth < 0) {
            return null;
        }
        int sample = Math.max(options.inSampleSize, 1);
        long required = decodedBytes > 0 ? decodedBytes
                : (long) (options.outWidth / sample) * (options.outHeight / sample) * 4;
        if (required <= 0) {
            return null;
        }
        while (!inBitmapPool.isEmpty()) {
            Bitmap inBitmap = inBitmapPool.pop();
            if (inBitmap == null || inBitmap.isRecycled()) {
                continue;
            }
            if (inBitmap.isMutable() && required <= inBitmap.getAllocationByteCount()) {
                return inBitmap;
            }
            postRecyclableBitmap(inBitmap);
        }
        return null;
    }


    public void setOneShot(boolean oneShot) {
        mOneShot = oneShot;
        loopMaxCount = 0;
        currentLoop = 0;
    }

    public void setStepFrame(int stepFrame) {
        if(stepFrame < 0) return;
        this.stepFrame = stepFrame;
    }

    public void setLoopMaxCount(int loopMaxCount) {
        this.loopMaxCount = loopMaxCount;
        this.currentLoop = 0;
        this.mOneShot = true;
    }

    private void addFrame(int resId, int duration) {
        this.addFrame(new AnimationFrame(resId, duration));
    }
    public void addFrame(AnimationFrame frame){
        mAnimationDuration += frame.getDuration();
        mFrames.add(frame);
    }

    /**
     * add all frames of animation
     *
     * @param resIds   resource id of drawable
     * @param duration milliseconds
     */
    void setFrames(int[] resIds, int duration) {
        removeAllFrames();
        for (int resId : resIds) {
            addFrame(resId,duration);
        }
    }

    /**
     * clear all frames
     */
    private void removeAllFrames() {
        mAnimationDuration = 0;
        mFrames.clear();
    }

    private void nextFrame(boolean unschedule) {
        int nextFrame = mCurrentFrame + stepFrame;
        final int numFrames = mFrames.size();
        boolean oneShot = mOneShot;
        boolean isLastFrame = (oneShot  && loopMaxCount <= currentLoop)&& nextFrame > (numFrames - stepFrame);
        // loop
        if ((!oneShot || loopMaxCount > currentLoop)&& nextFrame >= numFrames) {
            nextFrame = 0;
            currentLoop++;
        }
        setFrame(nextFrame, unschedule, !isLastFrame);
    }

    public boolean isOneShot() {
        return mOneShot;
    }

    private void emptyFrame() {
        scheduleSelf(this, SystemClock.uptimeMillis() + mFrames.get(mCurrentFrame).getDuration());
        evictAllCache();
    }

    private void setFrame(int frame, boolean unschedule, boolean animate) {
        if (frame >= mFrames.size()) {
            return;
        }
        mCurrentFrame = frame;
        mAnimating = animate;
        selectFrame(frame, false);
        if (unschedule || animate) {
            unscheduleSelf(this);
        }
        int duration = computeStepDuration(frame,stepFrame);
        if (animate) {
            mCurrentFrame = frame;
            mRunning = true;
            scheduleSelf(this, SystemClock.uptimeMillis() + duration);
        }
        selectFrame(frame + stepFrame, true);
    }

    private int computeStepDuration(int frame, int step) {
        if(step <= 1){
            return mFrames.get(frame).getDuration();
        }
        int duration = 0;
        for (int i = 0; i < step; i++) {
            int next = frame + i;
            if (next < mFrames.size()) {
                duration += mFrames.get(next).getDuration();
            }
        }
        return duration;
    }

    @Override
    public boolean handleMessage(Message msg) {
        switch (msg.what){
            case MSG_BITMAP_RECYCLE:
                recycleBitmap(msg);
                break;
            case MSG_BITMAP_EVICT:
                Object obj = msg.obj;
                if(!(obj instanceof Bitmap)){
                    break;
                }
                Bitmap bitmap = (Bitmap) obj;
                if(!bitmap.isRecycled()){
                   if(inBitmapPool.size() < 3){
                       inBitmapPool.offer(bitmap);
                   }else{
                       bitmap.recycle();
                   }
                }
                break;
            case MSG_SET_CACHE_SIZE:
                sharedCache.resize(msg.arg1);
                break;
        }
        return false;
    }

    private static void recycleBitmap(Message msg) {
        Object obj = msg.obj;
        if(!(obj instanceof Bitmap)){
            return;
        }
        Bitmap bitmap = (Bitmap) obj;
        if(!bitmap.isRecycled()){
            bitmap.recycle();
        }
    }


    @Override
    public void invalidateSelf() {
        Callback callback = getCallback();
        if (callback != null) {
            callback.invalidateDrawable(this);
        }
    }


    @Override
    public void unscheduleSelf(Runnable what) {
        mRunning = false;
        super.unscheduleSelf(what);
    }

    private void selectFrame(int idx, boolean isPreload) {
        if (idx < 0 || mFrames.size() <= idx) {
            return;
        }
        AnimationFrame frame = mFrames.get(idx);
        int resourceId = frame.getResourceId();

        Bitmap cacheBitmap = sharedCache.get(resourceId);

        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            if (!isPreload) {
                invalidateBitmap(BitmapSource.create(cacheBitmap, resourceId, false));
            }
            return;
        }
        BitmapDecodeTask task = new BitmapDecodeTask("LazyAnimationDrawable#" + idx, mResource,frame,isPreload);
        task.executeOnHandler(mTaskHandler);
    }


    @Override
    public void inflate(@NonNull Resources r, @NonNull XmlPullParser parser, @NonNull AttributeSet attrs, @Nullable Resources.Theme theme) throws XmlPullParserException, IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            super.inflate(r, parser, attrs, theme);
        } else {
            super.inflate(r, parser, attrs);
        }
        inflateDrawable(r, parser, attrs, theme);
        inflateFirst();
    }


    @Override
    public void inflate(Resources r, XmlPullParser parser, AttributeSet attrs) throws XmlPullParserException, IOException {
        super.inflate(r, parser, attrs);
        inflateDrawable(r, parser, attrs, null);
        inflateFirst();
    }

    /** Parse the frame table now and defer decoding until start(). */
    @Nullable
    public static LazyAnimationDrawable fromFixedSize(Resources res, int resId, int width, int height) {
        return fromFixedSize(res, resId, width, height, null);
    }

    @Nullable
    public static LazyAnimationDrawable fromFixedSize(Resources res, int resId, int width, int height,
                                                       @Nullable SparseArray<AnimationFrame[]> frameCache) {
        LazyAnimationDrawable drawable = new LazyAnimationDrawable(res);
        drawable.setFixedMinimumSize(width, height);
        drawable.setSuggestedBounds(new Rect(0, 0, width, height));
        drawable.decodeForFixedSize = width > 0 && height > 0;
        AnimationFrame[] frames = frameCache == null ? null : frameCache.get(resId);
        if (frames != null) {
            drawable.setOneShot(true);
            for (AnimationFrame frame : frames) drawable.addFrame(frame);
            return drawable;
        }

        XmlResourceParser parser = res.getXml(resId);
        try {
            int event;
            do {
                event = parser.next();
            } while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT);
            if (event != XmlPullParser.START_TAG || !"animation-list".equals(parser.getName())) {
                return null;
            }
            drawable.inflateDrawable(res, parser, parser, null);
            // Cache only visible, one-shot frame tables to preserve other XML settings.
            if (frameCache != null && drawable.isOneShot() && drawable.isVisible()) {
                frameCache.put(resId, drawable.mFrames.toArray(new AnimationFrame[drawable.mFrames.size()]));
            }
            return drawable;
        } catch (IOException | XmlPullParserException e) {
            Log.w(TAG, "Unable to load animation " + resId, e);
            return null;
        } finally {
            parser.close();
        }
    }

    private void inflateDrawable(Resources r, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) throws XmlPullParserException, IOException {
        final TypedArray a = obtainAttributes(r, theme, attrs, AnimationDrawable);
        inflateWithAttributes(r, parser, a, AnimationDrawable_visible);
        updateStateFromTypedArray(a);
        a.recycle();

        inflateChildElements(r, parser, attrs, theme);
    }

    @SuppressWarnings("ResourceType")
    private void inflateChildElements(Resources r, XmlPullParser parser, AttributeSet attrs,
                                      Resources.Theme theme) throws XmlPullParserException, IOException {
        int type;

        final int innerDepth = parser.getDepth() + 1;
        int depth;
        while ((type = parser.next()) != XmlPullParser.END_DOCUMENT
                && ((depth = parser.getDepth()) >= innerDepth || type != XmlPullParser.END_TAG)) {
            if (type != XmlPullParser.START_TAG) {
                continue;
            }

            if (depth > innerDepth || !parser.getName().equals("item")) {
                continue;
            }

            final TypedArray a = obtainAttributes(r, theme, attrs, AnimationDrawableItem);

            try {
                int duration = a.getInt(AnimationDrawableItem_duration, -1);
                TypedValue value = new TypedValue();
                if (duration <= 0 || !a.getValue(AnimationDrawableItem_drawable, value)
                        || value.resourceId == 0 || TextUtils.isEmpty(value.string)) {
                    continue;
                }
                String path = value.string.toString().toLowerCase(java.util.Locale.ROOT);
                if (path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg")
                        || path.endsWith(".webp")) {
                    addFrame(value.resourceId, duration);
                }
            } finally {
                a.recycle();
            }
        }
    }

    @SuppressWarnings("ResourceType")
    private void updateStateFromTypedArray(TypedArray a) {
        mOneShot = a.getBoolean(AnimationDrawable_oneshot, mOneShot);
    }

    /**
     * Obtains styled attributes from the theme, if available, or unstyled
     * resources if the theme is null.
     */
    private TypedArray obtainAttributes(
            Resources res, Resources.Theme theme, AttributeSet set, int[] attrs) {
        if (theme == null) {
            return res.obtainAttributes(set, attrs);
        }
        return theme.obtainStyledAttributes(set, attrs, 0, 0);
    }

    /**
     * Inflate a Drawable from an XML resource.
     *
     * @throws XmlPullParserException
     * @throws IOException
     */
    private void inflateWithAttributes(Resources r, XmlPullParser parser, TypedArray attrs, int
            visibleAttr)
            throws XmlPullParserException, IOException {
        boolean visible = attrs.getBoolean(visibleAttr, true);
        setVisible(visible, false);
    }

    public int getDuration(int index) {
        int frame = getFrame(index);
        if(frame < 0){
            return 0;
        }
        AnimationFrame animationFrame = mFrames.get(frame);
        return animationFrame.getDuration();
    }

    public Drawable getDrawableOfFrame(int index) {
        int frame = getFrame(index);
        if(frame < 0){
            return null;
        }
        AnimationFrame animationFrame = mFrames.get(frame);
        String filePath = animationFrame.filePath;
        Bitmap bitmap = sharedCache.get(animationFrame.mResourceId);
        if(bitmap == null) {
            if(TextUtils.isEmpty(filePath)) {
                bitmap = decodeBitmap(mResource, animationFrame.mResourceId, 0, 0, false);
            }else{
                bitmap = decodeBitmap(mResource, animationFrame.mResourceId,filePath, 0, 0, false);
            }
        }
        if(bitmap != null){
            return new BitmapDrawable(mResource,bitmap);
        }
        return null;
    }


    public boolean isLoopFinish() {
        if(loopMaxCount > 0) {
            return currentLoop >= loopMaxCount;
        }
        return false;
    }

    /**
     * Drop the decoding job on to async to
     */
    private class BitmapDecodeTask  implements Runnable{

        private final String taskName;
        private final AnimationFrame frame;
        private final boolean isPreload;
        private Resources mResource;

        public BitmapDecodeTask(String taskName, Resources resources, AnimationFrame frame,boolean isPreload) {
            this.mResource = resources;
            this.taskName = taskName;
            this.frame = frame;
            this.isPreload =  isPreload;
        }

        @SuppressLint("NewApi")
        protected BitmapSource doInBackground() {
            if (frame == null  || mResource == null|| !mAnimating) {
                return null;
            }
            String filePath = frame.filePath;
            int resId = frame.mResourceId;
            boolean isPreload = this.isPreload;

            Bitmap bitmap = null;

            Rect bounds = getSuggestedBounds();
            if(bounds == null){
                bounds = getBounds();
            }
            if(bounds.width() == 0 || bounds.height() == 0){
                Callback callback = getCallback();
                if(callback instanceof View){
                    bounds.right = ((View) callback).getWidth();
                    bounds.bottom = ((View) callback).getHeight();
                }
            }
            try {
                long startTime = SystemClock.uptimeMillis();
                if(TextUtils.isEmpty(filePath)) {
                    bitmap = decodeBitmap(mResource, resId, bounds.width(), bounds.height(), true);
                }else{
                    bitmap = decodeBitmap(mResource, resId,filePath, bounds.width(), bounds.height(), true);
                }
                if(isLoggable){
                    Log.d(TAG,this.taskName+ " decodeBitmap cost "+(SystemClock.uptimeMillis() - startTime));
                }
            } catch (OutOfMemoryError e) {
                Log.w(TAG, "decode bitmap failed, maybe too large", e);
                System.gc();
                try {
                    if(TextUtils.isEmpty(filePath)) {
                        bitmap = decodeBitmap(mResource, resId, bounds.width(), bounds.height(), true);
                    }else{
                        bitmap = decodeBitmap(mResource, resId,filePath, bounds.width(), bounds.height(), true);
                    }
                }catch (OutOfMemoryError oom){
                    resId = -1;
                }
            }
            return BitmapSource.create(bitmap, resId, isPreload);
        }

        protected void onPostExecute(BitmapSource source) {
            if (!mAnimating || source == null) {
                return;
            }
            invalidateBitmap(source);
        }

        @Override
        public void run() {
            BitmapSource bitmapSource = doInBackground();
            mHandler.post(new Runnable() {
                @Override
                public void run() {
                    onPostExecute(bitmapSource);
                }
            });
        }

        public void executeOnHandler(Handler taskHandler) {
            if(taskHandler == null){
                return;
            }
            taskHandler.post(this);
        }
    }

    static class BitmapSource {
        Bitmap bitmap;
        int resId;
        boolean isPreload;

        public static BitmapSource create(Bitmap bitmap, int resId, boolean isPreload) {
            return new BitmapSource(bitmap, resId, isPreload);
        }

        public BitmapSource(Bitmap bitmap, int resId, boolean isPreload) {
            this.bitmap = bitmap;
            this.resId = resId;
            this.isPreload = isPreload;
        }
    }

    private void invalidateBitmap(BitmapSource source) {
        if (source == null) {
            return;
        }
        Bitmap result = source.bitmap;
        int resId = source.resId;
        if (result != null && !result.isRecycled()) {
            if (!source.isPreload) {
                Bitmap lastBitmap = LazyAnimationDrawable.this.mCurrentBitmap;
                computeBitmapSize(result);
                LazyAnimationDrawable.this.mCurrentBitmap = result;

                if (lastBitmap != null
                        && lastBitmap != result
                        && !lastBitmap.isRecycled()
                        && !sharedCache.lookup(lastBitmap)) {
                    postRecyclableBitmap(lastBitmap);
                }
                invalidateSelf();

            }
            if(resId != -1 && !sharedCache.lookup(result)) {
                sharedCache.put(resId, result);
            }
        }
    }

    private void postRecyclableBitmap(Bitmap lastBitmap) {
        Message.obtain(mTaskHandler,MSG_BITMAP_RECYCLE, lastBitmap).sendToTarget();
    }

    /**
     * Clear all cache and notify gc
     */
    private void evictAllCache() {
        sharedCache.evictAll();
    }



    public ConstantState getConstantState() {
        return new ConstantState() {
            @Override
            public LazyAnimationDrawable newDrawable() {
                return new LazyAnimationDrawable(LazyAnimationDrawable.this);
            }

            @Override
            public int getChangingConfigurations() {
                return 0;
            }
        };
    }

    public int getCurrentFrame() {
        return mCurrentFrame;
    }

    public int getFrame(int index) {
        if (index >= mFrames.size() || index < 0) {
            return -1;
        }
        return index;
    }


    public void setFitXY(boolean fitXY) {
        this.isFitXY = fitXY;
    }

    public int getNumberOfFrames() {
        return mFrames.size();
    }

    public long getDuration() {
        return mAnimationDuration;
    }

    public void setFixedMinimumSize(int fixedMinimumHWidth,int fixedMinimumHeight) {
        this.fixedMinimumWidth = fixedMinimumHWidth;
        this.fixedMinimumHeight = fixedMinimumHeight;
    }

    @Override
    public int getMinimumWidth() {
        if (fixedMinimumWidth > 0) {
            return fixedMinimumWidth;
        }
        return getIntrinsicWidth();
    }

    public int getLoopMaxCount() {
        return loopMaxCount;
    }

    @Override
    public int getMinimumHeight() {
        if(fixedMinimumHeight > 0) {
            return fixedMinimumHeight;
        }
        return getIntrinsicHeight();
    }

    @Override
    public void setFilterBitmap(boolean filter) {
        this.filterBitmap = filter;
        if(filter){
            if(this.mPaint == null){
                this.mPaint = new Paint();
            }
            this.mPaint.setDither(true);
            this.mPaint.setFilterBitmap(true);
            return;
        }
        if(this.mPaint != null){
            this.mPaint.setFilterBitmap(false);
        }
    }

    @Override
    public boolean isFilterBitmap() {
        return filterBitmap;
    }

    public void setSuggestedBounds(Rect suggestedBounds,boolean drawWithSuggesetBound) {
        this.suggestedBounds = suggestedBounds;
        this.drawWithAdviceBound = drawWithSuggesetBound;
    }
    public void setSuggestedBounds(Rect suggestedBounds) {
        setSuggestedBounds(suggestedBounds,false);
    }

    private Rect getSuggestedBounds() {
        return suggestedBounds;
    }
}
