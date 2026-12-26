// Modified for XFrameAnimation: relocated to the public runtime namespace.
package io.github.soloong.xframe.animation;

import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.List;

/**
 * Loads an animation list and selects a player from its generated atlas metadata.
 *
 * Original class credit: chaobin (2017).
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class LazyAnimationDrawableInflater {
    public static Drawable getDrawable(Resources res, TypedArray array, int index) {
        TypedValue value = new TypedValue();
        array.getValue(index, value);
        return loadFromXml(value, res);
    }
    public static Drawable getDrawable(Resources res, int resId, Resources.Theme theme) {
        return getDrawable(res, resId, theme, null);
    }

    public static Drawable getDrawable(Resources res, int resId, Resources.Theme theme, Looper looper) {
        try (XmlResourceParser parser = res.getXml(resId)) {
            return createFromXml(res, parser, theme, looper);
        } catch (XmlPullParserException | IOException | RuntimeException | OutOfMemoryError e) {
            Log.w("XFrame", "Cannot load animation " + resId + " (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    public static Drawable getDrawable(Resources res, String basePath, String resourcePath, Looper looper) {
        AnimationXmlPullParser.AnimationResource resource = AnimationXmlPullParser.parseXmlFromPath(resourcePath);
        if (resource == null || resource.isEmpty()) {
            return null;
        }
        LazyAnimationDrawable drawable = new LazyAnimationDrawable(res, looper);
        List<AnimationXmlPullParser.FileAnimationFrame> frameList = resource.getFrameList();
        for (int i = 0; i < frameList.size(); i++) {
            AnimationXmlPullParser.FileAnimationFrame frame = frameList.get(i);
            AnimationFrame af = new AnimationFrame(i, basePath, frame.getDrawableName(), frame.getDuration());
            if (!TextUtils.isEmpty(af.getFilePath())) {
                drawable.addFrame(af);
            }
        }
        drawable.setOneShot(resource.isOneShot());
        return drawable;
    }

    public static Drawable loadFromXml(TypedValue value, Resources res) {
        if (value == null || value.resourceId == 0 || value.string == null
                || !value.string.toString().endsWith(".xml")) return null;
        return getDrawable(res, value.resourceId, null);
    }

    public static Drawable createFromXml(Resources r, XmlPullParser parser, Resources.Theme theme, Looper looper)
        throws XmlPullParserException, IOException {
        AttributeSet attrs = Xml.asAttributeSet(parser);

        int type;
        while ((type = parser.next()) != XmlPullParser.START_TAG &&
            type != XmlPullParser.END_DOCUMENT) {
            // Empty loop
        }

        if (type != XmlPullParser.START_TAG) {
            return null;
        }

        Drawable drawable = createFromXmlInner(r, parser, attrs, theme,looper);

        return drawable;
    }

    public static Drawable createFromXmlInner(Resources r, XmlPullParser parser, AttributeSet attrs,
                                              Resources.Theme theme,Looper looper) throws XmlPullParserException, IOException {
        final Drawable drawable;

        final String name = parser.getName();
        if (name.equals("animation-list")) {
            // Only transformed XML carries an asset path. Unprocessed resources always
            // retain their original items, including standalone consumers of this library.
            String atlas = null;
            int mode = 0;
            for (int i = 0; i < attrs.getAttributeCount(); i++) {
                String key = attrs.getAttributeName(i);
                if ("xframeAtlas".equals(key)) {
                    atlas = attrs.getAttributeValue(i);
                }
                if ("precompile".equals(key)) {
                    mode = attrs.getAttributeIntValue(i, 0);
                }
            }
            if (mode != 0 && !TextUtils.isEmpty(atlas)) {
                AtlasAnimationDrawable.Sheet sheet = new AtlasAnimationDrawable.Sheet(
                        r.getAssets(), atlas, r.getDisplayMetrics().densityDpi);
                if (sheet.getFrameCount() > 0) return sheet.newDrawable();
                if (mode != 2) return null;
                // both retains the original <item> elements for Lazy.
            }
            if(looper == null) {
                drawable = new LazyAnimationDrawable(r);
            }else{
                drawable = new LazyAnimationDrawable(r,looper);
            }
        } else {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                    ? Drawable.createFromXmlInner(r, parser, attrs, theme)
                    : Drawable.createFromXmlInner(r, parser, attrs);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            drawable.inflate(r, parser, attrs, theme);
        } else {
            drawable.inflate(r, parser, attrs);
        }
        if (drawable instanceof LazyAnimationDrawable
                && ((LazyAnimationDrawable) drawable).getFrameCount() == 0) return null;
        return drawable;
    }
}
