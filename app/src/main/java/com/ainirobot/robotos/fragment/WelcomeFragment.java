package com.ainirobot.robotos.fragment;

import android.content.Context;
import android.view.View;

import androidx.fragment.app.Fragment;

import com.ainirobot.robotos.R;

public class WelcomeFragment extends BaseFragment {

    @Override
    public View onCreateView(Context context) {
        View root = mInflater.inflate(R.layout.fragment_restaurant_welcome, null, false);
        hideBackView();
        hideResultView();

        root.findViewById(R.id.btn_guest_arrived).setOnClickListener(v ->
            switchFragment(TableGridFragment.newInstance())
        );

        root.findViewById(R.id.btn_map_setup).setOnClickListener(v ->
            switchFragment(MapSetupFragment.newInstance())
        );

        return root;
    }

    public static Fragment newInstance() {
        return new WelcomeFragment();
    }
}
