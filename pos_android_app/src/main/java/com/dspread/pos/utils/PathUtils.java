package com.dspread.pos.utils;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class PathUtils {
    private static final String TAG = "PathUtils";

    // 将 content:// Uri 的内容复制到 app cache 目录并返回 File
    // targetFilename: 想要在缓存中的文件名（例如 upload_123.txt）
    public static File uriToCachedFile(Context context, Uri uri, String targetFilename) {
        try {
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) return null;

            File outFile = new File(context.getCacheDir(), targetFilename);
            OutputStream out = new FileOutputStream(outFile);

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            out.close();
            in.close();

            Log.d(TAG, "Copied to cache: " + outFile.getAbsolutePath() + " size=" + outFile.length());
            return outFile;
        } catch (Exception e) {
            Log.w(TAG, "uriToCachedFile error", e);
            return null;
        }
    }

    // 根据本地绝对路径返回 File（可用于 uploadFromPath）
    public static File pathStringToFile(String path) {
        if (path == null) return null;
        File f = new File(path);
        return f.exists() && f.canRead() ? f : null;
    }
}