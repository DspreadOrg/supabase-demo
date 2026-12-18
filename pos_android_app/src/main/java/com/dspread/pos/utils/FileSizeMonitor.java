package com.dspread.pos.utils;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FileSizeMonitor {

    public static final String LOCAL_PATH = "/data/aplog/com.dspread.pos_android_app/transactionTimeRecord.txt";
    private static final long MAX_FILE_SIZE = 1 * 1024 * 1024; // 5MB in bytes

    // 创建线程池
    private static final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * 接口定义，用于回调删除结果
     */
    public interface FileDeleteCallback {
        void onSuccess();

        void onFailed(String errorMessage);

        void onFileNotExist();

        void onFileSizeNormal();
    }

    /**
     * 异步检查文件大小并删除超过限制的文件
     *
     * @param callback 删除结果回调
     */
    public static void checkAndDeleteIfExceedLimitAsync(FileDeleteCallback callback) {
        executorService.execute(() -> {
            try {
                File file = new File(LOCAL_PATH);

                // 检查文件是否存在
                if (!file.exists()) {
                    postToMainThread(() -> {
                        if (callback != null) callback.onFileNotExist();
                    });
                    return;
                }

                // 获取文件大小
                long fileSize = file.length();
                final double fileSizeMB = fileSize / (1024.0 * 1024.0);

                // 如果文件大小不超过5M，回调
                if (fileSize <= MAX_FILE_SIZE) {
                    postToMainThread(() -> {
                        if (callback != null) {
                            callback.onFileSizeNormal();
                            // 可以添加日志记录当前大小
                            logFileSize(fileSizeMB);
                        }
                    });
                    return;
                }

                // 文件大小超过5M，尝试删除
                boolean deleted = file.delete();
                postToMainThread(() -> {
                    if (deleted) {
                        if (callback != null) {
                            callback.onSuccess();
                            logDeletionSuccess(fileSizeMB);
                        }
                    } else {
                        if (callback != null) {
                            callback.onFailed("删除文件失败，可能是权限问题");
                        }
                    }
                });

            } catch (SecurityException e) {
                postToMainThread(() -> {
                    if (callback != null) {
                        callback.onFailed("权限异常: " + e.getMessage());
                    }
                });
            } catch (Exception e) {
                postToMainThread(() -> {
                    if (callback != null) {
                        callback.onFailed("未知异常: " + e.getMessage());
                    }
                });
            }
        });
    }

    /**
     * 直接在子线程中删除文件，不关心结果（无回调版本）
     */
    public static void deleteFileIfExceedLimitNoCallback(Context context) {
        executorService.execute(() -> {
            try {
                File file = new File(context.getExternalFilesDir(null).getAbsolutePath() + File.separator + "PosLog.txt");
               //&& file.length() > MAX_FILE_SIZE
                if (file.exists()) {
                    file.delete();
                }
            } catch (Exception e) {
                // 静默处理异常
            }
        });
    }

    /**
     * 强制删除文件（不管大小）
     *
     * @param callback 删除结果回调
     */
    public static void forceDeleteFileAsync(FileDeleteCallback callback) {
        executorService.execute(() -> {
            try {
                File file = new File(LOCAL_PATH);
                if (!file.exists()) {
                    postToMainThread(() -> {
                        if (callback != null) callback.onFileNotExist();
                    });
                    return;
                }

                boolean deleted = file.delete();
                postToMainThread(() -> {
                    if (deleted && callback != null) {
                        callback.onSuccess();
                    } else if (callback != null) {
                        callback.onFailed("强制删除失败");
                    }
                });
            } catch (Exception e) {
                postToMainThread(() -> {
                    if (callback != null) {
                        callback.onFailed("强制删除异常: " + e.getMessage());
                    }
                });
            }
        });
    }

    /**
     * 定期检查文件大小（在子线程中）
     *
     * @param intervalSeconds 检查间隔（秒）
     * @param callback        回调
     */
    public static void schedulePeriodicCheck(final int intervalSeconds, final FileDeleteCallback callback) {
        executorService.execute(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                checkAndDeleteIfExceedLimitAsync(callback);
                try {
                    Thread.sleep(intervalSeconds * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });
    }

    /**
     * 停止所有任务
     */
    public static void shutdown() {
        if (!executorService.isShutdown()) {
            executorService.shutdownNow();
        }
    }

    /**
     * 主线程回调
     */
    private static void postToMainThread(Runnable runnable) {
        mainHandler.post(runnable);
    }

    /**
     * 记录日志（示例方法）
     */
    private static void logFileSize(double fileSizeMB) {
        // 这里可以添加您的日志记录逻辑
        System.out.println("文件大小正常: " + String.format("%.2f", fileSizeMB) + " MB");
    }

    private static void logDeletionSuccess(double fileSizeMB) {
        // 这里可以添加您的日志记录逻辑
        System.out.println("文件已删除，原大小: " + String.format("%.2f", fileSizeMB) + " MB");
    }

    /**
     * 获取文件大小信息（异步版本）
     */
    public interface FileSizeCallback {
        void onFileSize(double sizeMB, long sizeBytes);

        void onFileNotExist();
    }

    public static void getFileSizeInfoAsync(FileSizeCallback callback) {
        executorService.execute(() -> {
            File file = new File(LOCAL_PATH);
            if (!file.exists()) {
                postToMainThread(() -> {
                    if (callback != null) callback.onFileNotExist();
                });
                return;
            }

            long sizeBytes = file.length();
            double sizeMB = sizeBytes / (1024.0 * 1024.0);

            postToMainThread(() -> {
                if (callback != null) callback.onFileSize(sizeMB, sizeBytes);
            });
        });
    }
}