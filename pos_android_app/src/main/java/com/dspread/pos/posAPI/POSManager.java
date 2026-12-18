package com.dspread.pos.posAPI;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;

import com.dspread.pos.common.enums.POS_TYPE;
import com.dspread.pos.common.enums.TransCardMode;
import com.dspread.pos.ui.payment.PaymentResult;
import com.dspread.pos.utils.DeviceUtils;
import com.dspread.pos.utils.FileUtils;
import com.dspread.pos.utils.HandleTxnsResultUtils;
import com.dspread.pos.utils.TRACE;
import com.dspread.pos.utils.USBClass;
import com.dspread.pos_android_app.R;
import com.dspread.xpos.CQPOSService;
import com.dspread.xpos.QPOSService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.core.content.ContextCompat;
import me.goldze.mvvmhabit.utils.SPUtils;
import me.goldze.mvvmhabit.utils.ToastUtils;

public class POSManager {
    private static volatile POSManager instance;
    private QPOSService pos;
    private Context context;
    private QPOSServiceListener listener;
    // Callback management
    private final List<ConnectionServiceCallback> connectionCallbacks = new CopyOnWriteArrayList<>();
    private final List<PaymentServiceCallback> transactionCallbacks = new CopyOnWriteArrayList<>();
    private final List<UploadLogServiceCallback> uploadLogCallbacks = new CopyOnWriteArrayList<>();
    private Handler mainHandler;
    private CountDownLatch connectLatch;
    private PaymentResult paymentResult;
    private POS_TYPE posType;
    private boolean isICC;

    private POSManager(Context context) {
        this.context = context.getApplicationContext();
        this.listener = new QPOSServiceListener();
        mainHandler = new Handler(Looper.getMainLooper());
        paymentResult = new PaymentResult();
    }

    /**
     * Initialize POSManager with application context
     *
     * @param context Application context
     */
    public static void init(Context context) {
        getInstance(context);
    }

    public static POSManager getInstance(Context context) {
        if (instance == null) {
            synchronized (POSManager.class) {
                if (instance == null) {
                    instance = new POSManager(context);
                }
            }
        }
        return instance;
    }

    /**
     * Get singleton instance of POSManager
     *
     * @return POSManager instance
     */
    public static POSManager getInstance() {
        if (instance == null) {
            throw new IllegalStateException("POS must be initialized with context first");
        }
        return instance;
    }

    /**
     * Connect to POS device
     *
     * @param deviceAddress Device address (Bluetooth address or USB port)
     * @param callback      Callback to handle connection events
     */
    public void connect(String deviceAddress, ConnectionServiceCallback callback) {
        connectLatch = new CountDownLatch(1);
        registerConnectionCallback(callback);
        // start connect
        connect(deviceAddress);
        try {
            boolean waitSuccess = connectLatch.await(30, TimeUnit.SECONDS);
            if (!waitSuccess) {
                TRACE.i("Connection timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Connection interrupted", e);
        }

    }

    public void connect(String deviceAddress) {
        // 空串与 null 均视为未指定地址，走 UART 通道
        if (deviceAddress != null && !deviceAddress.isEmpty()) {
            if (deviceAddress.contains(":")) {
                posType = POS_TYPE.BLUETOOTH;
                initMode(QPOSService.CommunicationMode.BLUETOOTH);
                pos.setDeviceAddress(deviceAddress);
                pos.connectBluetoothDevice(true, 25, deviceAddress);
            } else {
                posType = POS_TYPE.USB;
                // 添加空值检查，防止NullPointerException
                HashMap<String, UsbDevice> deviceMap = USBClass.getMdevices();
                if (deviceMap != null) {
                    UsbDevice usbDevice = deviceMap.get(deviceAddress);
                    initMode(QPOSService.CommunicationMode.USB_OTG_CDC_ACM);
                    pos.openUsb(usbDevice);
                } else {
                    notifyConnectionCallbacks(cb -> cb.onRequestQposDisconnected());
                }
            }
        } else {
            posType = POS_TYPE.UART;
            initMode(QPOSService.CommunicationMode.UART);
            pos.openUart();
        }
    }

    public void initMode(QPOSService.CommunicationMode mode) {
        pos = QPOSService.getInstance(context, mode);
        if (pos == null) {
            return;
        }
        if (mode == QPOSService.CommunicationMode.USB_OTG_CDC_ACM) {
            pos.setUsbSerialDriver(QPOSService.UsbOTGDriver.CDCACM);
        }
        //  pos.setContext(context);
        Handler handler = new Handler(Looper.getMainLooper());

        pos.initListener(handler, listener);
    }

    public QPOSService getQPOSService() {
        return pos;
    }

    public void releasePosService() {
        pos = null;
    }


    public void setICC(boolean ICC) {
        isICC = ICC;
    }

    /**
     * Check if device is ready for transaction
     *
     * @return true if device is connected and ready
     */
    public boolean isDeviceConnected() {
        return pos != null && pos.isQposPresent();
    }

    public void setDeviceAddress(String address) {
        pos.setDeviceAddress(address);
    }

    public QPOSService.TransactionType getTransType() {
        String transactionTypeString = SPUtils.getInstance().getString("transactionType", "");
        if (transactionTypeString.isEmpty()) {
            transactionTypeString = "GOODS";
        }
        return HandleTxnsResultUtils.getTransactionType(transactionTypeString);
    }

    public QPOSService.CardTradeMode getCardTradeMode() {
        String modeName = SPUtils.getInstance().getString("cardMode", "");

        QPOSService.CardTradeMode cardTradeMode;
        if (modeName.isEmpty()) {
            if (DeviceUtils.isSmartDevices()) {
//                pos.setCardTradeMode(QPOSService.CardTradeMode.SWIPE_TAP_INSERT_CARD_NOTUP);
                cardTradeMode = QPOSService.CardTradeMode.SWIPE_TAP_INSERT_CARD_NOTUP;
            } else {
                cardTradeMode = QPOSService.CardTradeMode.SWIPE_TAP_INSERT_CARD;
            }
        } else {
            cardTradeMode = TransCardMode.valueOf(modeName).getCardTradeModeValue();
        }
        return cardTradeMode;
    }

    /**
     * Start a payment transaction
     *
     * @param amount   Transaction amount
     * @param callback Callback to handle payment events
     */
    public void startTransaction(String amount, PaymentServiceCallback callback) {
        if (!isDeviceConnected()) {
            return;
        }

        if (callback != null) {
            registerPaymentCallback(callback);
        }

        int currencyCode = SPUtils.getInstance().getInt("currencyCode", 156);
        pos.setCardTradeMode(getCardTradeMode());
        pos.setAmount(amount, "", String.valueOf(currencyCode), getTransType());
        pos.setFormatId(QPOSService.FORMATID.DUKPT);
        pos.doTrade(60);
    }

    public void getDeviceId() {
        if (pos != null) {
            Hashtable<String, Object> posIdTable = pos.syncGetQposId(5);
            String posId = posIdTable.get("posId") == null ? "" : (String) posIdTable.get("posId");
            SPUtils.getInstance().put("posID", posId);
            TRACE.i("posid :" + SPUtils.getInstance().getString("posID"));
        }
    }


    public String getFirmwareVersion() {
        if (pos != null) {
            Hashtable<String, Object> posInfoData = pos.syncGetQposInfo(60);
            TRACE.d("firmwareVersion:" + posInfoData.toString());
            Pattern pattern = Pattern.compile("firmwareVersion=([^,]+)");
            Matcher matcher = pattern.matcher(posInfoData.toString());
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return "";
    }

    /**
     * Cancel ongoing transaction
     */
    public void cancelTransaction() {
        if (pos != null) {
            pos.cancelTrade();
        }
    }

    public void doEmvAPP() {
        if (pos != null) {
            pos.doEmvApp(QPOSService.EmvOption.START);
        }
    }

    public void sendTime(String terminalTime) {
        pos.sendTime(terminalTime);
    }

    public void selectEmvApp(int position) {
        pos.selectEmvApp(position);
    }

    public void cancelSelectEmvApp() {
        if (pos != null) {
            pos.cancelSelectEmvApp();
        }
    }

    public void pinMapSync(String value, int timeout) {
        if (pos != null) {
            pos.pinMapSync(value, timeout);
        }
    }

    public void cancelPin() {
        if (pos != null) {
            pos.cancelPin();
        }
    }

    public boolean isOnlinePin() {
        return pos.isOnlinePin();
    }

    public int getCvmPinTryLimit() {
        return pos.getCvmPinTryLimit();
    }

    public void bypassPin() {
        if (pos != null) {
            pos.sendPin("".getBytes());
        }
    }

    public void sendCvmPin(String pinBlock, boolean isEncrypted) {
        if (pos != null) {
            pos.sendCvmPin(pinBlock, isEncrypted);
        }
    }

    public Hashtable<String, byte[]> getIsoFormat4PinBlockParams() {
        return pos.getIsoFormat4PinBlockParams();
    }

    public Hashtable<String, String> getNFCBatchData() {
        return pos.getNFCBatchData();
    }

    public void sendOnlineProcessResult(String tlv) {
        if (pos != null) {
            pos.sendOnlineProcessResult(tlv);
        }
    }

    public Hashtable<String, String> anlysEmvIccData(String tlv) {
        return pos.anlysEmvIccData(tlv);
    }

    public void updateEMVConfig(String fileName) {
        //ex: emv_profile_tlv.xml
        pos.updateEMVConfigByXml(new String(FileUtils.readAssetsLine(fileName, context)));
    }

    public void updateDeviceFirmware(Activity activity, String blueTootchAddress) {
        if (ActivityCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            //request permission
            ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1001);
        } else {
            byte[] data = FileUtils.readAssetsLine("CR100_master.asc", activity);
            if (data != null) {
                int updateResult = pos.updatePosFirmware(data, blueTootchAddress);
                if (updateResult == -1) {
                    Toast.makeText(activity, "please keep the device charging", Toast.LENGTH_LONG).show();
                }
            }
        }
    }

    public void close() {
        TRACE.d("start close");
        if (pos == null || posType == null) {
            TRACE.d("return close");
        } else if (posType == POS_TYPE.BLUETOOTH) {
            pos.disconnectBT();
        } else if (posType == POS_TYPE.BLUETOOTH_BLE) {
            pos.disconnectBLE();
        } else if (posType == POS_TYPE.UART) {
            pos.closeUart();
        } else if (posType == POS_TYPE.USB) {
            pos.closeUsb();
        } else {
            pos.disconnectBT();
        }
        SPUtils.getInstance().put("deviceAddress", "");
        releasePosService();
    }

    public boolean isDeviceReady() {
        if (pos != null && pos.isQposPresent()) {
            return true;
        }
        return false;
    }


    public int updatePosFirmware(byte[] data, String bluetoothAddress) {
        //goBoot();
        return pos.updatePosFirmware(data, bluetoothAddress);

    }

  /*  private void goBoot() {
        try {
            pos.powerOnAndOffD20(0);
            Thread.sleep(500);
            pos.d20RstN(0);
            pos.powerOnAndOffD20(1);
            Thread.sleep(3000);
            pos.d20RstN(1);
            Thread.sleep(3000);
            pos.d20RstN(0);
            Thread.sleep(2000);
            pos.d20RstN(1);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }*/


    public int getUpdateProgress() {
        int progress = 0;
        if (pos != null) {
            progress = pos.getUpdateProgress();
        }
        return progress;
    }


    public void resetPos() {
        if (pos != null) {
            pos.resetQPosStatus();
        }
    }

    public void sendApdu() {
        pos.sendApdu("");
    }

    public void powerOnIcc() {
        pos.powerOnIcc();
    }

    public void powerOnIcc(String encryptType, String cardType) {
        pos.powerOnIcc(encryptType, cardType);
    }

    public void powerOffIcc() {
        pos.powerOffIcc();
    }

    public void sendApduByNFC(String data, int timeout) {
        pos.sendApduByNFC(data, timeout);
    }

    public void sendApduByNFC(String data) {
        pos.sendApduByNFC(data);
    }

    public void powerOnNFC(boolean isboolean, int timeOut) {
        pos.powerOnNFC(isboolean, timeOut);

    }

    public void powerOnNFC(int timeOut) {
        pos.powerOnNFC(timeOut);

    }

    public void powerOffNFC(int timeOut) {
        pos.powerOffNFC(timeOut);
    }

    public void powerOffNFC() {
        pos.powerOffNFC();
    }

    /**
     * register payment callback
     */
    public void registerPaymentCallback(PaymentServiceCallback callback) {
        if (callback != null && !transactionCallbacks.contains(callback)) {
            transactionCallbacks.add(callback);
        }
    }

    /**
     * register connection service callback
     */
    public void registerConnectionCallback(ConnectionServiceCallback callback) {
        if (callback != null && !connectionCallbacks.contains(callback)) {
            connectionCallbacks.add(callback);
            TRACE.d("registerConnectionCallback success, callback=" + callback.getClass().getName()
                    + ", size=" + connectionCallbacks.size());
        } else {
            TRACE.w("registerConnectionCallback ignored, callback is " + (callback == null ? "null" : "duplicate")
                    + ", size=" + connectionCallbacks.size());
        }
    }

    public void unregisterCallbacks() {
        connectionCallbacks.clear();
        transactionCallbacks.clear();
    }

    private void notifyConnectionCallbacks(CallbackAction<ConnectionServiceCallback> action) {
        mainHandler.post(() -> {
            TRACE.d("notifyConnectionCallbacks start, size=" + connectionCallbacks.size());
            for (ConnectionServiceCallback callback : connectionCallbacks) {
                try {
                    action.execute(callback);
                    TRACE.d("notifyConnectionCallbacks executed: " + callback.getClass().getName());
                } catch (Exception e) {
                    TRACE.e("Error in connection callback: " + e.getMessage());
                }
            }
        });
    }

    private void notifyTransactionCallbacks(CallbackAction<PaymentServiceCallback> action) {
        mainHandler.post(() -> {
            for (PaymentServiceCallback callback : transactionCallbacks) {
                try {
                    action.execute(callback);
                } catch (Exception e) {
                    TRACE.e("Error in transaction callback: " + e.getMessage());
                }
            }
        });
    }

    private void notifyUploadCallbacks(CallbackAction<UploadLogServiceCallback> action) {
        mainHandler.post(() -> {
            for (UploadLogServiceCallback callback : uploadLogCallbacks) {
                try {
                    action.execute(callback);
                } catch (Exception e) {
                    TRACE.e("Error in connection callback: " + e.getMessage());
                }
            }
        });
    }

    @FunctionalInterface
    private interface CallbackAction<T> {
        void execute(T callback) throws Exception;
    }

    private class QPOSServiceListener extends CQPOSService {

        @Override
        public void onRequestDevice() {
            TRACE.d("onRequestDevice");
            List<UsbDevice> deviceList = getPermissionDeviceList();
            UsbManager mManager = (UsbManager)context.getSystemService(Context.USB_SERVICE);
            for (int i = 0; i < deviceList.size(); i++) {
                UsbDevice usbDevice = deviceList.get(i);
                if (usbDevice.getVendorId() == 2965 || usbDevice.getVendorId() == 0x03EB) {
                    if (mManager.hasPermission(usbDevice)) {
                        pos.setPermissionDevice(usbDevice);
                    } else {
                        devicePermissionRequest(mManager, usbDevice);
                    }
                }
            }
        }
        private static final String ACTION_USB_PERMISSION = "com.android.example.USB_PERMISSION";


        private void devicePermissionRequest(UsbManager mManager, UsbDevice usbDevice) {
            PendingIntent mPermissionIntent;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                mPermissionIntent = PendingIntent.getBroadcast(context, 0, new Intent("com.android.example.USB_PERMISSION"), PendingIntent.FLAG_IMMUTABLE);
            } else {
                mPermissionIntent = PendingIntent.getBroadcast(context, 0, new Intent("com.android.example.USB_PERMISSION"), 0);
            }
            IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
            ContextCompat.registerReceiver(context, mUsbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            mManager.requestPermission(usbDevice, mPermissionIntent);
        }



        private final BroadcastReceiver mUsbReceiver = new BroadcastReceiver() {

            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (ACTION_USB_PERMISSION.equals(action)) {
                    synchronized (this) {
                        UsbDevice device = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                        if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                            if (device != null) {
                                // call method to set up device communication
                                TRACE.i("usb" + "permission granted for device " + device);
                                pos.setPermissionDevice(device);
                            }
                        } else {
                            TRACE.i("usb" + "permission denied for device " + device);

                        }
                        context.unregisterReceiver(mUsbReceiver);
                    }
                }
            }
        };


        private List getPermissionDeviceList() {
            UsbManager mManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
            List deviceList = new ArrayList<UsbDevice>();
            // check for existing devices
            for (UsbDevice device : mManager.getDeviceList().values()) {
                deviceList.add(device);
            }
            return deviceList;

        }
        @Override
        public void onReturnCustomConfigResult(boolean isSuccess, String result) {
            super.onReturnCustomConfigResult(isSuccess, result);
            TRACE.d("onReturnCustomConfigResult isSuccess:" + isSuccess + " result:" + result);
            notifyConnectionCallbacks(cb -> cb.onReturnCustomConfigResult(isSuccess, result));
            TRACE.d("onReturnCustomConfigResult isSuccess below:" + isSuccess + " result:" + result);
        }

        @Override
        public void onReturnDeviceCertAndSignatureResult(String certificates, String signature) {
            super.onReturnDeviceCertAndSignatureResult(certificates, signature);
        }

        @Override
        public void onReturnSpLogResult(String data) {

            TRACE.d("onReturnSpLogResult");
            notifyUploadCallbacks(cb -> cb.onReturnSpLogResult(data));
        }

        @Override
        public void onRequestQposConnected() {
            if (connectLatch != null) {
                connectLatch.countDown();
            }
            SPUtils.getInstance().put("device_type", posType.name());
            SPUtils.getInstance().put("isConnected", true);
            notifyConnectionCallbacks(cb -> cb.onRequestQposConnected());
        }

        @Override
        public void onRequestQposDisconnected() {
            SPUtils.getInstance().put("isConnected", false);
            SPUtils.getInstance().put("device_type", "");
            releasePosService();
            if (connectLatch != null) {
                connectLatch.countDown();
            }
            notifyConnectionCallbacks(cb -> cb.onRequestQposDisconnected());
        }

        @Override
        public void onRequestNoQposDetected() {
            SPUtils.getInstance().put("isConnected", false);
            SPUtils.getInstance().put("device_type", "");
            releasePosService();
            if (connectLatch != null) {
                connectLatch.countDown();
            }
            notifyConnectionCallbacks(cb -> cb.onRequestNoQposDetected());
        }

        @Override
        public void onReturnNFCApduResult(boolean result, String apdu, int apduLen) {
            TRACE.d("onReturnNFCApduResult apdu:" + apdu);
            notifyTransactionCallbacks(cb -> cb.onReturnNFCApduResult(result, apdu, apduLen));
        }


        @Override
        public void onReturnPowerOnNFCResult(boolean result, QPOSService.CardsType cardType, String atr, int atrLen) {
            TRACE.d("onReturnPowerOnNFCResult result:" + result);
            notifyTransactionCallbacks(cb -> cb.onReturnPowerOnNFCResult(result, cardType, atr, atrLen));
        }

        @Override
        public void onReturnPowerOffNFCResult(boolean result) {
            TRACE.d("onReturnPowerOffNFCResult result:" + result);
            notifyTransactionCallbacks(cb -> cb.onReturnPowerOffNFCResult(result));
        }

        @Override
        public void onDoTradeResult(QPOSService.DoTradeResult result, Hashtable<String, String> decodeData) {
            notifyTransactionCallbacks(cb -> cb.onDoTradeResult(result, decodeData));
        }

        @Override
        public void onRequestTransactionResult(QPOSService.TransactionResult transactionResult) {
            paymentResult.setStatus(transactionResult.name());
            notifyTransactionCallbacks(cb -> cb.onTransactionResult(paymentResult));
        }

        @Override
        public void onRequestTime() {
            notifyTransactionCallbacks(cb -> cb.onRequestTime());
        }

        @Override
        public void onRequestSelectEmvApp(ArrayList<String> appList) {
            notifyTransactionCallbacks(cb -> cb.onRequestSelectEmvApp(appList));
        }

        @Override
        public void onRequestOnlineProcess(String tlv) {
            notifyTransactionCallbacks(cb -> cb.onRequestOnlineProcess(tlv));
        }

        @Override
        public void onRequestBatchData(String tlv) {
            paymentResult.setTlv(tlv);
//            notifyTransactionCallbacks(cb -> cb.onTransactionResult(true,paymentResult));
        }

        @Override
        public void onRequestDisplay(QPOSService.Display displayMsg) {
            TRACE.i("parent onRequestDisplay");
            notifyTransactionCallbacks(cb -> cb.onRequestDisplay(displayMsg));
        }

        @Override
        public void onError(QPOSService.Error errorState) {
            TRACE.i("onError = " + errorState);
            paymentResult.setStatus(errorState.name());
            if (errorState == QPOSService.Error.BAD_SWIPE) {
                ToastUtils.showLong(context.getString(R.string.bad_swipe));
                return;
            }
            notifyTransactionCallbacks(cb -> cb.onTransactionResult(paymentResult));
        }

        @Override
        public void onReturnReversalData(String tlv) {
            paymentResult.setTlv(tlv);
            paymentResult.setTransResult("Reversal");
//            notifyTransactionCallbacks(cb -> cb.onTransactionResult(false,paymentResult));
        }

        @Override
        public void onEmvICCExceptionData(String tlv) {
            paymentResult.setTlv(tlv);
            paymentResult.setTransResult("Emv ICC Exception");
//            notifyTransactionCallbacks(cb -> cb.onTransactionResult(false, paymentResult));
        }

        @Override
        public void onGetCardInfoResult(Hashtable<String, String> cardInfo) {
            notifyTransactionCallbacks(cb -> cb.onGetCardInfoResult(cardInfo));
        }

        @Override
        public void onRequestSetPin() {
            notifyTransactionCallbacks(cb -> cb.onRequestSetPin());
        }

        @Override
        public void onReturnGetPinInputResult(int num, QPOSService.PinError error, int minLen, int maxLen) {
            super.onReturnGetPinInputResult(num, error, minLen, maxLen);
            notifyTransactionCallbacks(cb -> cb.onReturnGetPinInputResult(num, error, minLen, maxLen));
        }

        @Override
        public void onQposRequestPinResult(List<String> dataList, int offlineTime) {
            notifyTransactionCallbacks(cb -> cb.onQposRequestPinResult(dataList, offlineTime));
        }

        @Override
        public void onTradeCancelled() {
            paymentResult.setStatus("Cancel");
//            notifyTransactionCallbacks(cb -> cb.onTransactionResult(false, paymentResult));
        }
    }


    /**
     * Upload log to server
     */
    public void uploadPosLogToServer() {
        if (pos != null) {
            pos.getSmartDeviceSPLog(QPOSService.PosSpLogType.POSSPAPPLOG);
        }
    }


    public void registerUploadLogCallback(UploadLogServiceCallback callback) {
        if (callback != null && !uploadLogCallbacks.contains(callback)) {
            uploadLogCallbacks.add(callback);
        }
    }

    public void unregisterUploadLogCallback() {
        if (uploadLogCallbacks != null) {
            uploadLogCallbacks.clear();
        }
    }

}
