package com.dspread.pos;

import com.dspread.pos.common.manager.FragmentCacheManager;
import com.dspread.pos.posAPI.POSManager;
import com.dspread.pos.ui.main.MainActivity;
import com.dspread.pos.utils.TRACE;
import com.dspread.pos_android_app.R;

import me.goldze.mvvmhabit.base.BaseApplication;
import me.goldze.mvvmhabit.crash.CaocConfig;

public class TerminalApplication extends BaseApplication {
    @Override
    public void onCreate() {
        super.onCreate();
        CaocConfig.Builder.create()
                .backgroundMode(CaocConfig.BACKGROUND_MODE_SILENT)
                .enabled(true)
                .showErrorDetails(false)
                .showRestartButton(true)
                .errorDrawable(R.mipmap.ic_dspread_logo)
                .restartActivity(MainActivity.class)
                .apply();
        FragmentCacheManager.getInstance();
        TRACE.setContext(this);
        POSManager.init(this);
    }
}
