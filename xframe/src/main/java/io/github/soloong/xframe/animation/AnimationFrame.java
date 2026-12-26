package io.github.soloong.xframe.animation;

import android.text.TextUtils;

import java.io.File;
import java.io.FilenameFilter;

/**
 * Describes one timed frame backed by an Android resource or a local image file.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class AnimationFrame {
    String filePath;
    int mResourceId;
    int mDuration;

    public AnimationFrame(int resourceId, int duration) {
        mResourceId = resourceId;
        mDuration = duration;
    }

    public AnimationFrame(int resourceId,String basePath , String fileName, int duration) {
        this.mResourceId = resourceId;
        this.mDuration = duration;

        String bestPath = findBestPath(basePath, fileName);
        if(TextUtils.isEmpty(bestPath)) return;

        this.filePath = new File(bestPath).getAbsolutePath();
    }

    public String getFilePath() {
        return filePath;
    }


    private static String findBestPath(String basePath, String fileName) {
        File file = new File(basePath);
        String[] extensions = {".webp",".png",".jpeg",".jpg"};
        for (String e : extensions) {
            String targetFile = findFileName(file,fileName, e);
            if(!TextUtils.isEmpty(targetFile)){
                return targetFile;
            }
        }

        return null;
    }

    private static String findFileName(File baseFile,String fileName, String extName) {
        File file = new File(baseFile, fileName + extName);
        if(file.exists()) {
            return file.getAbsolutePath();
        }
        return null;
    }

    int getResourceId() {
        return mResourceId;
    }

    int getDuration() {
        return mDuration;
    }
}
