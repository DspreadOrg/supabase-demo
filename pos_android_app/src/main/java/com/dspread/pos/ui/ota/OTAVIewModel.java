package com.dspread.pos.ui.ota;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import com.dspread.pos.common.base.BaseAppViewModel;
import com.dspread.pos.posAPI.POSManager;
import com.dspread.pos.utils.DeviceUtils;
import com.dspread.pos.utils.FileUtils;
import com.dspread.pos.utils.TRACE;

import androidx.annotation.NonNull;
import androidx.databinding.ObservableBoolean;
import androidx.lifecycle.MutableLiveData;
import me.goldze.mvvmhabit.binding.command.BindingCommand;
import me.goldze.mvvmhabit.utils.SPUtils;

public class OTAVIewModel extends BaseAppViewModel {
    private static final String TAG = "OTAVIewModel";

    // OTA更新进度
    public MutableLiveData<Integer> otaProgress = new MutableLiveData<>(0);
    // OTA更新状态
    public MutableLiveData<String> otaStatus = new MutableLiveData<>();

    public MutableLiveData<String> spVersionStatus = new MutableLiveData<>();

    // 更新成功标志
    public MutableLiveData<Boolean> otaSuccess = new MutableLiveData<>(false);
    // 更新错误标志
    public MutableLiveData<Boolean> otaError = new MutableLiveData<>(false);
    // 进度条可见状态
    public MutableLiveData<Boolean> isProgressVisible = new MutableLiveData<>(false);
    // EMV更新进度条可见状态
    public MutableLiveData<Boolean> isEmvProgressVisible = new MutableLiveData<>(false);
    // 固件升级加载动画可见状态
    public ObservableBoolean isLoadingVisible = new ObservableBoolean(false);
    // EMV更新状态
    public MutableLiveData<String> emvUpdateStatus = new MutableLiveData<>();

    // 用于UI线程更新的Handler
    private Handler uiHandler;
    // 更新线程
    private UpdateThread updateThread;

    public BindingCommand upgradeCommand = new BindingCommand(() -> {
        otaStatus.setValue("Device firmware is not included in the public demo.");
    });


    public BindingCommand upgradeEMV = new BindingCommand(() -> {
        // 检查设备是否连接
        if (!POSManager.getInstance().isDeviceReady()) {
            emvUpdateStatus.setValue("Device not connected");
            return;
        }
        // 提示开始更新EMV
        emvUpdateStatus.setValue("EMV Update Start...");
        isEmvProgressVisible.setValue(true);
        POSManager.getInstance().updateEMVConfig("emv_profile_tlv.xml");
    });

    public BindingCommand getSPCommand = new BindingCommand(() -> {
        // 检查设备是否连接
        // POSManager.getInstance().resetPos();
        getSpVersion();
    });

    private void getSpVersion() {
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                String firmwareVersion = POSManager.getInstance().getFirmwareVersion();

                TRACE.d("获取版本号" + firmwareVersion);
                otaStatus.setValue(firmwareVersion);
            }
        }, 100);
    }

    public OTAVIewModel(@NonNull Application application) {
        super(application);
        uiHandler = new Handler(Looper.getMainLooper());
        // 检查设备是否连接

        if (!POSManager.getInstance().isDeviceReady()) {
            TRACE.d("Device not connected");
            otaStatus.setValue("Deviceconnected");
        } else {
            otaStatus.setValue("Device connected, please charge and upgrade");
        }

        // getSPVersion();
    }

    public void getSPVersion() {
        String firmwareVersion = POSManager.getInstance().getFirmwareVersion();
        otaStatus.setValue(firmwareVersion);
    }


    /**
     * 开始固件更新
     *
     * @param fileName 固件文件名
     */
    public void startUpdateProdFirmware(String fileName) {
        TRACE.d("startUpdateDevFirmware：" + fileName);
        // 重置状态
        otaProgress.setValue(0);
        otaSuccess.setValue(false);
        otaError.setValue(false);
        isProgressVisible.setValue(true); // 显示进度条
        if (!POSManager.getInstance().isDeviceReady()) {
            TRACE.d("Device not connected");
            otaStatus.setValue("Device not connected");
            otaError.postValue(true);
            isProgressVisible.setValue(false); // 隐藏进度条
            isLoadingVisible.set(false); // 隐藏加载动画
            return;
        }

        // 读取固件文件
        byte[] data = FileUtils.readAssetsLine(fileName, context);
        if (data == null || data.length == 0) {
            TRACE.d("data is null");
            otaStatus.setValue("Firmware file is empty");
            otaError.postValue(true);
            isProgressVisible.setValue(false); // 隐藏进度条
            isLoadingVisible.set(false); // 隐藏加载动画
            return;
        }

        // 开始更新
        otaStatus.setValue("Starting firmware update...");
        String bluetoothAddress = SPUtils.getInstance().getString("bluetoothAddress");
        // 执行固件更新
        new Thread(() -> {
            int updateResult = POSManager.getInstance().updatePosFirmware(data, "");
            if (updateResult == -1) {
                TRACE.d("not charge");
                uiHandler.post(() -> {
                    otaStatus.setValue("Please keep the device charging");
                    otaError.postValue(true);
                    isProgressVisible.setValue(false); // 隐藏进度条
                    isLoadingVisible.set(false); // 隐藏加载动画
                });
                return;
            }

            // 启动更新进度线程
            updateThread = new UpdateThread();
            updateThread.start();
        }).start();

    }

    /**
     * 固件更新线程
     */
    private class UpdateThread extends Thread {
        private boolean cancelFlag = false;

        @Override
        public void run() {
            while (!cancelFlag) {
                try {
                    Thread.sleep(1000); // 每秒检查一次进度
                    // 获取更新进度
                    final int progress = POSManager.getInstance().getUpdateProgress();
                    TRACE.d("Update progress: " + progress + "%");

                    uiHandler.post(() -> {
                        otaProgress.setValue(progress);
                        otaStatus.setValue("Updating firmware: " + progress + "%");
                    });
                    // 检查是否更新完成
                    if (progress >= 100) {
                        uiHandler.post(() -> {
                            otaStatus.setValue("Update completed successfully!");
                            otaSuccess.postValue(true);
                            isProgressVisible.setValue(false); // 隐藏进度条
                            isLoadingVisible.set(false); // 隐藏加载动画
                            // getSpVersion();
                        });
                        break;
                    }
                } catch (InterruptedException e) {
                    e.printStackTrace();
                    uiHandler.post(() -> {
                        otaError.postValue(true);
                        otaStatus.setValue("Update interrupted: " + e.getMessage());
                        isProgressVisible.setValue(false); // 隐藏进度条
                        isLoadingVisible.set(false); // 隐藏加载动画
                    });
                    break;
                } catch (Exception e) {
                    e.printStackTrace();
                    uiHandler.post(() -> {
                        otaError.postValue(true);
                        otaStatus.setValue("Update failed: " + e.getMessage());
                        isProgressVisible.setValue(false); // 隐藏进度条
                        isLoadingVisible.set(false); // 隐藏加载动画
                    });
                    break;
                }
            }
        }

        public void cancelSelf() {
            cancelFlag = true;
        }
    }

    /**
     * 检查并升级固件
     */
    private void checkAndUpgrade() {
        otaStatus.setValue("Checking for updates...");
        isProgressVisible.setValue(true); // 检查更新阶段保持进度条可见
        // 模拟检查更新过程
        new Thread(() -> {
            try {
                uiHandler.post(() -> {
                    otaStatus.setValue("Update available. Starting upgrade...");
                    String deviceModel = DeviceUtils.getPhoneModel();
                    if ("D60".equals(deviceModel)) {
                        startUpdateProdFirmware("D60(debug Xflash)_master.asc");
                    } else if ("D80".equals(deviceModel)) {
                        startUpdateProdFirmware("D80(debug Xflash)_master.asc");
                    }else if ("D50".equals(deviceModel)) {
                        startUpdateProdFirmware("new_D50R.bin");
                    }else if("D35".equalsIgnoreCase(deviceModel)){
                        startUpdateProdFirmware("D35yj_master.asc");
                    }else {
                        startUpdateProdFirmware("QPOSPlus_V591.50.242.5_debug_202611251726_signkey=9A85.asc");
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
                uiHandler.post(() -> {
                    otaError.postValue(true);
                    otaStatus.setValue("Failed to check for updates: " + e.getMessage());
                    isProgressVisible.setValue(false); // 隐藏进度条
                });
            }
        }).start();
    }
}