package io.github.soloong.xframe.animation;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;

import java.io.IOException;
import java.io.InputStream;

/**
 * Samples local image files and packaged resources for the requested display size.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class BitmapUtils {

    public static Bitmap decodeBitmapFromResources(Resources res, int resId, int reqWidth, int reqHeight ) {
        TypedValue value = new TypedValue();
        BitmapFactory.Options options = new BitmapFactory.Options();
        if (reqWidth > 0 && reqHeight > 0) {
            options.inJustDecodeBounds = true;
            BitmapUtils.decodeBitmapResource(res, value, resId, options);
            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;
        }

        options.inPreferredConfig = Bitmap.Config.RGB_565;
        options.inMutable = true;
        Bitmap src = BitmapUtils.decodeBitmapResource(res, value, resId, options);
        options.inBitmap = null;
        options.inMutable = true;

        return src;
    }

    public static Bitmap decodeBitmapResource(Resources res, TypedValue value, int id, BitmapFactory.Options opts) {
        Bitmap bm = null;
        InputStream is = null;
        try {
            is =  res.openRawResource(id, value);
            if (opts.inDensity == 0) {
                final int density = value.density;
                if (density == TypedValue.DENSITY_DEFAULT) {
                    opts.inDensity = DisplayMetrics.DENSITY_DEFAULT;
                } else if (density != TypedValue.DENSITY_NONE) {
                    opts.inDensity = density;
                }
            }
            if (opts.inTargetDensity == 0) {
                opts.inTargetDensity = res.getDisplayMetrics().densityDpi;
            }
            if(is != null) {
                bm = BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Exception e) {
        } finally {
            try {
                if (is != null) is.close();
            } catch (IOException e) {
            }
        }
        return bm;
    }

    public static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {

        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {

            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) > reqHeight && (halfWidth / inSampleSize) > reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }

    public static Bitmap decodeBitmapFromFile(Resources res, TypedValue value, String resourcePath, BitmapFactory.Options opts) {

        Bitmap bm = null;
        InputStream is = null;
        try {
            is = ResourceDiskLoader.openRawResourceFromFile(resourcePath);
            if (opts.inDensity == 0) {
                final int density = value.density;
                if (density == TypedValue.DENSITY_DEFAULT) {
                    opts.inDensity = DisplayMetrics.DENSITY_DEFAULT;
                } else if (density != TypedValue.DENSITY_NONE) {
                    opts.inDensity = density;
                }
            }
            if (opts.inTargetDensity == 0) {
                opts.inTargetDensity = res.getDisplayMetrics().densityDpi;
            }
            if(is != null) {
                bm = BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Exception e) {

            if (opts == null || (opts.inBitmap == null && !opts.inJustDecodeBounds)) {
                Log.w("BitmapUtils", "Decode animation frame failed: " + resourcePath + ", " + e);
            }
        } finally {
            try {
                if (is != null) is.close();
            } catch (IOException e) {
            }
        }
        return bm;

    }

    private Bitmap decodeBitmapFromFile(Resources res, String resourcePath, int reqWidth, int reqHeight, boolean isInBitmap) {
        TypedValue value = new TypedValue();

        BitmapFactory.Options options = new BitmapFactory.Options();
        if (reqWidth > 0 && reqHeight > 0) {
            options.inJustDecodeBounds = true;
            BitmapUtils.decodeBitmapFromFile(res, value, resourcePath, options);
            options.inSampleSize = BitmapUtils.calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;
        }

        options.inPreferredConfig = Bitmap.Config.RGB_565;
        options.inMutable = true;
        Bitmap src = BitmapUtils.decodeBitmapFromFile(res, value, resourcePath, options);
        options.inBitmap = null;
        options.inMutable = true;

        return src;
    }
}
