package com.dspread.pos.ui.keyinjection;

import android.app.Application;

import androidx.annotation.NonNull;
import me.goldze.mvvmhabit.base.BaseViewModel;
import me.goldze.mvvmhabit.bus.event.SingleLiveEvent;

public class KeyInjectionViewModel extends BaseViewModel {

    public KeyInjectionViewModel(@NonNull Application application) {
        super(application);
        // 检查设备是否连接

    }

    // LiveData for Key Injection status
    public SingleLiveEvent<String> injectionStatus = new SingleLiveEvent<>();

    // Command to start Key Injectio
}