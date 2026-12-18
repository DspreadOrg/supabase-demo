package com.dspread.pos.ui.setting.device_config;

import android.app.Application;
import android.icu.util.Currency;

import androidx.annotation.NonNull;
import androidx.databinding.ObservableField;
import androidx.lifecycle.MutableLiveData;


import com.dspread.pos.common.enums.PaymentType;
import com.dspread.pos.common.enums.TransCardMode;
import com.dspread.pos_android_app.R;
import java.util.Comparator;

import java.util.ArrayList;
import java.util.List;

import me.goldze.mvvmhabit.base.BaseViewModel;

public class DeviceConfigSelectionViewModel extends BaseViewModel {
    public ObservableField<String> searchText = new ObservableField<>("");
    public MutableLiveData<List<DeviceConfigItem>> currencyList = new MutableLiveData<>();
    private List<DeviceConfigItem> allCurrencies = new ArrayList<>();

    public void init(int type) {
        allCurrencies.clear(); // Clear old data
        switch (type) {
            case DeviceConfigActivity.TYPE_CURRENCY:
                initCurrencyList();
                break;
            case DeviceConfigActivity.TYPE_TRANSACTION:
                initTransactionList();
                break;
            case DeviceConfigActivity.TYPE_CARD_MODE:
                initCardModeList();
                break;
        }
    }
    
    public DeviceConfigSelectionViewModel(@NonNull Application application) {
        super(application);
    }

    private void initTransactionList() {
        String[] types = PaymentType.getValues();
        for (int i = 0 ; i < types.length; i++) {
            String type = types[i];
            allCurrencies.add(new DeviceConfigItem(
                    type,
                    type,
                    R.drawable.ic_transaction_type,
                    0
            ));
        }
        currencyList.setValue(allCurrencies);
    }

    private void initCurrencyList() {
        List<Currency> currencies = new ArrayList<>(Currency.getAvailableCurrencies());
        currencies.sort(Comparator.comparing(Currency::getCurrencyCode));
        for (Currency currency : currencies) {
            int numericCode = currency.getNumericCode();
            if (numericCode > 0) {
                allCurrencies.add(new DeviceConfigItem(
                        currency.getCurrencyCode(), currency.getDisplayName(),
                        R.drawable.ic_transaction_type, numericCode));
            }
        }
        currencyList.setValue(allCurrencies);
    }

    private void initCardModeList() {
        String[] modes = TransCardMode.getCardTradeModes();
        for (int i = 0 ; i < modes.length; i++) {
            String mode = modes[i];
            allCurrencies.add(new DeviceConfigItem(
                    "",
                    mode,
                    R.drawable.ic_transaction_type,
                    0
            ));
        }
        currencyList.setValue(allCurrencies);
    }

    public void filterCurrencies(String query) {
        if (query.isEmpty()) {
            currencyList.setValue(allCurrencies);
        } else {
            List<DeviceConfigItem> filteredList = new ArrayList<>();
            for (DeviceConfigItem currency : allCurrencies) {
                if (currency.getName().toLowerCase().contains(query.toLowerCase()) ||
                        currency.getCode().toLowerCase().contains(query.toLowerCase())) {
                    filteredList.add(currency);
                }
            }
            currencyList.setValue(filteredList);
        }
    }
}