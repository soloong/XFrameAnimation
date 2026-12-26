package io.github.soloong.xframe.animation;

import android.text.TextUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;

import android.util.Log;

/**
 * Opens a local frame stream for the decoder. The caller owns the stream.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class ResourceDiskLoader {

    private static final String TAG = "ResourceDiskLoader";
    public static InputStream openRawResourceFromFile(String path) throws FileNotFoundException {

        try {
            if(TextUtils.isEmpty(path)){
                return null;
            }
            File file = new File(path);
            if(!file.exists()){
                return null;
            }
            return new FileInputStream(path);
        }catch (Exception e){
            Log.w(TAG, "Cannot open animation frame", e);
        }
        return null;
    }
}
