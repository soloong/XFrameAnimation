package io.github.soloong.xframe.animation;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads a trusted animation-list file and preserves the order and duration of its items.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class AnimationXmlPullParser {

    public static class FileAnimationFrame {
        private String drawableName;
        private int duration;

        public FileAnimationFrame(String drawableName, int duration) {
            this.drawableName = drawableName;
            this.duration = duration;
        }

        public String getDrawableName() { return drawableName; }
        public int getDuration() { return duration; }
    }

    public static class AnimationResource {
        private boolean isOneShot;
        private List<FileAnimationFrame> frameList;

        public AnimationResource() {
            frameList = new ArrayList<>();
        }

        public void setOneShot(boolean oneShot) { isOneShot = oneShot; }
        public boolean isOneShot() { return isOneShot; }
        public List<FileAnimationFrame> getFrameList() { return frameList; }
        public void addFrame(FileAnimationFrame frame) { frameList.add(frame); }

        public boolean isEmpty() {
            return frameList.isEmpty();
        }
    }

    /** Parse a local file path. A missing or malformed file returns null. */
    public static AnimationResource parseXmlFromPath(String fileName) {
        try (InputStream is = new FileInputStream(fileName)) {
            return parseInputStream(is);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private static AnimationResource parseInputStream(InputStream is) {
        AnimationResource animationData = null;
        FileAnimationFrame currentFrame = null;
        XmlPullParser parser = Xml.newPullParser();

        try {

            parser.setInput(is, "UTF-8");

            int eventType = parser.getEventType();

            while (eventType != XmlPullParser.END_DOCUMENT) {
                String tagName = parser.getName();

                switch (eventType) {
                    case XmlPullParser.START_DOCUMENT:

                        animationData = new AnimationResource();
                        break;

                    case XmlPullParser.START_TAG:

                        if (animationData == null) break;

                        if ("animation-list".equals(tagName)) {

                            String oneshot = parser.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android",
                                    "oneshot"
                                );
                            animationData.setOneShot("true".equals(oneshot));
                        }

                        else if ("item".equals(tagName)) {

                            String drawableAttr = parser.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android",
                                    "drawable"
                                );

                            String drawableName = "";
                            if (drawableAttr != null && drawableAttr.startsWith("@drawable/")) {
                                drawableName = drawableAttr.substring("@".length());
                            }

                            String durationStr = parser.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android",
                                    "duration"
                                );
                            int duration = 0;
                            if (durationStr != null) {
                                try {
                                    duration = Integer.parseInt(durationStr);
                                } catch (NumberFormatException e) {
                                    e.printStackTrace();
                                }
                            }

                            currentFrame = new FileAnimationFrame(drawableName, duration);
                        }
                        break;

                    case XmlPullParser.END_TAG:

                        if ("item".equals(tagName) && currentFrame != null) {

                            animationData.addFrame(currentFrame);
                            currentFrame = null;
                        }
                        break;
                }

                eventType = parser.next();
            }

        } catch (XmlPullParserException | IOException e) {
            e.printStackTrace();
            return null;
        }

        return animationData;
    }
}
