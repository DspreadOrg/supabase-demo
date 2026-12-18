package com.dspread.pos.posAPI;

public interface UploadLogServiceCallback {
    default void onReturnSpLogResult(String data) {}
}
