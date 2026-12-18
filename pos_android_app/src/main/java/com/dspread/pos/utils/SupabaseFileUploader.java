package com.dspread.pos.utils;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileInputStream;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

public class SupabaseFileUploader {
    private static final String TAG = "SupabaseUploader";

    // OkHttp client (使用 TimeUnit 而不是 Duration)
    private static final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onSuccess(int httpCode, @NonNull String responseBody);

        void onError(@NonNull Exception e, int httpCode, String responseBody);
    }

    public interface ProgressListener {
        void onProgress(long bytesWritten, long contentLength);
    }

    /**
     * 从 content Uri 上传文件到 Supabase Storage bucket "Buckets" 下的 log_app/ 路径
     *
     * @param context          Android context
     * @param supabaseUrl      e.g. "https://<project>.supabase.co"
     * @param accessToken      user's access token (not service_role)
     * @param sourceUri        content:// Uri 或 file:// Uri（若是 file:// 将直接使用）
     * @param filenameInBucket 上传到 bucket 下的文件名（例如 "transactionTimeRecord.txt"）
     */
    public static void uploadFromUri(
            Context context,
            String supabaseUrl,
            String accessToken,
            Uri sourceUri,
            String filenameInBucket,
            Callback callback,
            ProgressListener progressListener
    ) {
        executor.submit(() -> {
            File tmpFile = null;
            Response resp = null;
            try {
                // 1) 将 Uri 内容复制到缓存（避免外部存储权限问题）
                String targetName = "upload_" + System.currentTimeMillis() + ".txt";
                tmpFile = PathUtils.uriToCachedFile(context, sourceUri, targetName);

                if (tmpFile == null || !tmpFile.exists() || !tmpFile.canRead()) {
                    postError(callback, new Exception("Local file not exists or unreadable"), 0, null);
                    return;
                }

                Log.d(TAG, "Local file ready: " + tmpFile.getAbsolutePath() + " size=" + tmpFile.length());

                // 2) 构造上传 path: bucket = "Buckets", path = "log_app/{filenameInBucket}" （注意大小写）
                String bucket = "Buckets";
                String pathInBucket = "log_app/" + filenameInBucket;

                resp = performUpload(supabaseUrl, accessToken, bucket, pathInBucket, tmpFile, progressListener);

                int code = resp.code();
                String body = resp.body() != null ? resp.body().string() : "";

                if (resp.isSuccessful()) {
                    postSuccess(callback, code, body);
                } else {
                    postError(callback, new Exception("Upload failed with code " + code), code, body);
                }
            } catch (Exception e) {
                Log.w(TAG, "uploadFromUri error", e);
                postError(callback, e, resp != null ? resp.code() : -1, resp != null && resp.body() != null ? safeReadBody(resp) : null);
            } finally {
                if (resp != null) resp.close();
                // 可选：上传完成后删除临时文件
                if (tmpFile != null && tmpFile.exists()) {
                    try {
                        tmpFile.delete();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    /**
     * 直接从本地绝对路径上传（如果你已经有绝对路径并有权限）
     */
    public static void uploadFromPath(
            String supabaseUrl,
            String accessToken,
            String localPath,
            String filenameInBucket,
            Callback callback,
            ProgressListener progressListener
    ) {
        executor.submit(() -> {
            Response resp = null;
            try {
                File file = PathUtils.pathStringToFile(localPath);
                if (file == null || !file.exists() || !file.canRead()) {
                    postError(callback, new Exception("Local file not exists or unreadable: " + localPath), 0, null);
                    return;
                }

                Log.d(TAG, "Local file ready uploadFromPath: " + file.getAbsolutePath() + " size=" + file.length());
                String bucket = "log";
                String pathInBucket = filenameInBucket;
                resp = performUpload(supabaseUrl, accessToken, bucket, pathInBucket, file, progressListener);

                int code = resp.code();
                String body = resp.body() != null ? resp.body().string() : "";

                Log.d(TAG, "Local file ready uploadFromPath code: " + code + " body=" + body);


                if (resp.isSuccessful()) postSuccess(callback, code, body);
                else
                    postError(callback, new Exception("Upload failed with code " + code), code, body);
            } catch (Exception e) {
                Log.w(TAG, "uploadFromPath error", e);
                postError(callback, e, resp != null ? resp.code() : -1, resp != null && resp.body() != null ? safeReadBody(resp) : null);
            } finally {
                if (resp != null) resp.close();
            }
        });
    }

    // 内部执行上传
    private static Response performUpload(
            @NonNull String supabaseUrl,
            String accessToken,
            @NonNull String bucket,
            @NonNull String pathInBucket,
            @NonNull File file,
            ProgressListener progressListener
    ) throws Exception {
        // URL encode path segments
        String[] parts = pathInBucket.split("/");
        StringBuilder encodedPath = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) encodedPath.append("/");
            encodedPath.append(URLEncoder.encode(parts[i], "UTF-8"));
        }
        String encodedBucket = URLEncoder.encode(bucket, "UTF-8");
        String url = supabaseUrl + "/storage/v1/object/" + encodedBucket + "/" + encodedPath.toString();
        //String url = supabaseUrl + "/storage/Files/" + encodedBucket + "/" + encodedPath.toString();

        //String url = supabaseUrl + "/" + encodedBucket + "/" + encodedPath.toString();
        final String contentType = "text/plain; charset=utf-8";
        final MediaType mediaType = MediaType.parse(contentType);

        RequestBody requestBody = new RequestBody() {
            @Override
            public MediaType contentType() {
                return mediaType;
            }

            @Override
            public long contentLength() {
                return file.length();
            }

            @Override
            public void writeTo(@NonNull BufferedSink sink) {
                FileInputStream in = null;
                try {
                    in = new FileInputStream(file);
                    long total = 0;
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        sink.write(buffer, 0, read);
                        total += read;
                        if (progressListener != null) {
                            progressListener.onProgress(total, file.length());
                        }
                    }
                    sink.flush();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    try {
                        if (in != null) in.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        };

        Request.Builder rb = new Request.Builder()
                .url(url)
                .put(requestBody)
                .addHeader("Content-Type", contentType);

        TRACE.d("上传的路径URL:" + url);

        if (accessToken == null || accessToken.trim().isEmpty()) {
            throw new IllegalArgumentException("accessToken required");
        }
        rb.addHeader("Authorization", "Bearer " + accessToken);

        Request req = rb.build();
        return client.newCall(req).execute();
    }

    private static void postSuccess(@NonNull Callback cb, int httpCode, @NonNull String responseBody) {
        mainHandler.post(() -> cb.onSuccess(httpCode, responseBody));
    }

    private static void postError(@NonNull Callback cb, @NonNull Exception e, int httpCode, String responseBody) {
        mainHandler.post(() -> cb.onError(e, httpCode, responseBody));
    }

    private static String safeReadBody(Response resp) {
        try {
            return resp.body() != null ? resp.body().string() : null;
        } catch (Exception ex) {
            return null;
        }
    }
}
