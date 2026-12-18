package com.dspread.pos.ui.keyinjection;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import com.dspread.pos.TitleProviderListener;
import com.dspread.pos.posAPI.POSManager;
import com.dspread.pos.utils.TRACE;
import com.dspread.pos_android_app.R;
import com.dspread.pos_android_app.databinding.FragmentKeyInjectionBinding;

import androidx.annotation.Nullable;
import me.goldze.mvvmhabit.base.BaseFragment;

public class KeyInjectionFragment extends BaseFragment<FragmentKeyInjectionBinding, KeyInjectionViewModel> implements TitleProviderListener {

    @Override
    public int initContentView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return R.layout.fragment_key_injection;
    }

    @Override
    public int initVariableId() {
        return com.dspread.pos_android_app.BR.viewModel;
    }

    @Override
    public void initData() {
        super.initData();
        if (!POSManager.getInstance().isDeviceReady()) {
            TRACE.d("Device not connected");
            binding.textViewResult.setText("Device not connected");
        } else {
            binding.textViewResult.setText("Device connected");
        }
        binding.keyInjectBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                binding.textViewResult.setText("Start...");
                // Simulate Key Injection process
                //  POSManager.getInstance().resetPos();

                POSManager.getInstance().powerOnNFC(60);
            }
        });

        binding.sendApduByONFC.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {

                Toast.makeText(getContext(), "sendApduByONFC", Toast.LENGTH_SHORT).show();

                POSManager.getInstance().sendApduByNFC("1111111111111111",60);
            }
        });

        binding.poweroffnfc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Toast.makeText(getContext(), "powerOffNFC", Toast.LENGTH_SHORT).show();

                POSManager.getInstance().powerOffNFC(60);
            }
        });
    }

    @Override
    public void initViewObservable() {
        super.initViewObservable();
    }

    @Override
    public String getTitle() {
        return "Key Injection";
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