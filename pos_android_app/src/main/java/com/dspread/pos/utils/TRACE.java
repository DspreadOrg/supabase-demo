package com.dspread.pos.utils;

import android.content.Context;
import android.util.Log;

import com.dspread.pos_android_app.BuildConfig;

public class TRACE {
    public static String NEW_LINE = System.getProperty("line.separator");
    private static final String TAG = "POS_LOG";

    public static void setContext(Context context) {
        // The public build does not write transaction logs to files.
    }

    public static void v(String message) {
        if (BuildConfig.DEBUG) Log.v(TAG, message);
    }

    public static void i(String message) {
        if (BuildConfig.DEBUG) Log.i(TAG, message);
    }

    public static void w(String message) {
        if (BuildConfig.DEBUG) Log.w(TAG, message);
    }

    public static void e(Exception exception) {
        if (BuildConfig.DEBUG) Log.e(TAG, exception.toString());
    }

    public static void e(String message) {
        if (BuildConfig.DEBUG) Log.e(TAG, message);
    }

    public static void d(String message) {
        if (BuildConfig.DEBUG) Log.d(TAG, message);
    }

    public static void a(int number) {
        d(Integer.toString(number));
    }
}
