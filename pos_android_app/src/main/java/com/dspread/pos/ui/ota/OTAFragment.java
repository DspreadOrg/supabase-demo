package com.dspread.pos.ui.ota;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.view.WindowManager;

import com.dspread.pos.TitleProviderListener;
import com.dspread.pos.posAPI.ConnectionServiceCallback;
import com.dspread.pos.posAPI.POSManager;
import com.dspread.pos.utils.TRACE;
import com.dspread.pos_android_app.R;
import com.dspread.pos_android_app.databinding.FragmentOtaBinding;
import com.dspread.xpos.CQPOSService;

import java.util.Hashtable;

import androidx.annotation.Nullable;
import me.goldze.mvvmhabit.base.BaseFragment;
import me.goldze.mvvmhabit.utils.SPUtils;
import me.goldze.mvvmhabit.utils.ToastUtils;

public class OTAFragment extends BaseFragment<FragmentOtaBinding, OTAVIewModel> implements TitleProviderListener {

    private boolean isFirstLoad = true;
    private volatile ConnectionServiceCallback connectionCallback;

    @Override
    public int initContentView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return R.layout.fragment_ota;
    }

    @Override
    public int initVariableId() {
        return com.dspread.pos_android_app.BR.viewModel;
    }

    @SuppressLint("SetTextI18n")
    @Override
    public void initData() {
        super.initData();
        TRACE.d(" OTA Fragment initData");
        getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        initConnectionCallback();
        connectDevice();
    }


    private void initCallBack() {
        // 初始化回调
    }

    private void connectDevice() {
        new Thread(() -> {
            if (!POSManager.getInstance().isDeviceConnected()) {
                TRACE.d("Device not connected, attempting to connect");
                // OTAFragment 宿主 MainActivity 的 Intent 不携带 deviceAddress，
                // 设备地址由 ConnectionSettings 保存于 SPUtils，空串表示 UART 模式
                String deviceAddress = SPUtils.getInstance().getString("deviceAddress", "");
                TRACE.d("Device address: " + deviceAddress);
                POSManager.getInstance().connect(deviceAddress, connectionCallback);
            } else {
                // if device has connected, just register connection callback
                TRACE.d("Device already connected");
                POSManager.getInstance().registerConnectionCallback(connectionCallback);
            }

        }).start();
    }


    private void initConnectionCallback() {
        connectionCallback = new ConnectionServiceCallback() {
            @Override
            public void onRequestNoQposDetected() {
                ToastUtils.showLong("Device connected fail");
            }

            @Override
            public void onRequestQposConnected() {
                ToastUtils.showLong("Device connected");
               // loadSPVersion();

            }

            @Override
            public void onRequestQposDisconnected() {
                ToastUtils.showLong("Device disconnected");
            }

            @Override
            public void onReturnCustomConfigResult(boolean isSuccess, String result) {
                // 隐藏EMV更新进度条
                viewModel.isEmvProgressVisible.setValue(false);
                // 在TextView中显示EMV更新结果
                if (isSuccess) {
                    viewModel.emvUpdateStatus.setValue("EMV Update Success");
                } else {
                    viewModel.emvUpdateStatus.setValue("EMV Update Failed: " + result);
                }
                ToastUtils.showLong("update emv state:" + isSuccess);
            }
        };
    }




    @Override
    public void initViewObservable() {
        super.initViewObservable();
    }

    @Override
    public String getTitle() {
        return "OTA Update";
    }

    @Override
    public void onResume() {
        super.onResume();
        registerCallbackIfNeeded();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            // Fragment从隐藏变为可见时调用
            //loadSPVersion();
            registerCallbackIfNeeded();
        }
    }

    /**
     * 幂等重注册：registerConnectionCallback 内部有 contains 去重，
     * 防止回调列表被其他页面清空后 OTA 页面收不到 onReturnCustomConfigResult
     */
    private void registerCallbackIfNeeded() {
        if (connectionCallback != null) {
            POSManager.getInstance().registerConnectionCallback(connectionCallback);
        }
    }

    /**
     * 加载SP版本信息
     * 确保每次进入Fragment时都会执行
     */
    private void loadSPVersion() {
        if (viewModel != null) {
            TRACE.d("Loading SP version...");
            viewModel.getSPVersion();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
    }

    @Override
    public void onStop() {
        super.onStop();
    }
}