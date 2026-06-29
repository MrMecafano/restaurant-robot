package com.ainirobot.robotos.fragment;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.ainirobot.coreservice.client.Definition;
import com.ainirobot.coreservice.client.RobotApi;
import com.ainirobot.coreservice.client.listener.CommandListener;
import com.ainirobot.robotos.LocationStore;
import com.ainirobot.robotos.PinDialog;
import com.ainirobot.robotos.R;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MapSetupFragment extends BaseFragment {

    private static final String[][] LOCATIONS = {
        {"entrance", "Entrance (Home)"},
        {"table_1",  "Table 1"},
        {"table_2",  "Table 2"},
        {"table_3",  "Table 3"},
        {"table_4",  "Table 4"},
        {"table_5",  "Table 5"},
        {"table_6",  "Table 6"},
    };

    private TextView mStatusText;
    private TextView mInstructionsText;
    private TextView mDebugText;
    private final List<Button> mButtons = new ArrayList<>();

    @Override
    public View onCreateView(Context context) {
        View root = mInflater.inflate(R.layout.fragment_map_setup, null, false);
        hideBackView();
        hideResultView();

        mStatusText       = root.findViewById(R.id.setup_status);
        mInstructionsText = root.findViewById(R.id.setup_instructions);
        mDebugText        = root.findViewById(R.id.setup_debug);

        View restartBtn = root.findViewById(R.id.btn_restart_app);
        if (restartBtn != null) restartBtn.setVisibility(View.GONE);

        LinearLayout container = root.findViewById(R.id.setup_buttons_container);
        for (String[] loc : LOCATIONS) {
            Button btn = new Button(context);
            updateButtonLabel(btn, loc[0], loc[1]);
            btn.setTextColor(Color.WHITE);
            btn.setTextSize(15f);
            btn.setPadding(32, 24, 32, 24);
            btn.setEnabled(false);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(0, 10, 0, 0);
            btn.setLayoutParams(lp);

            final String locName = loc[0];
            final String label   = loc[1];
            btn.setOnClickListener(v -> saveLocation(locName, label, btn));
            container.addView(btn);
            mButtons.add(btn);
        }

        root.findViewById(R.id.btn_recheck).setOnClickListener(v -> checkMap());
        root.findViewById(R.id.btn_setup_back).setOnClickListener(v ->
            switchFragment(WelcomeFragment.newInstance())
        );
        root.findViewById(R.id.btn_change_pin).setOnClickListener(v ->
            PinDialog.showChangePinFlow(mActivity)
        );

        checkMap();
        return root;
    }

    private void updateButtonLabel(Button btn, String locName, String displayName) {
        boolean saved = LocationStore.has(mActivity, locName);
        if (saved) {
            btn.setText("✓  " + displayName + " — saved (tap to re-save)");
            btn.setBackgroundColor(0xFF1B5E20);
        } else {
            btn.setText("Save position as: " + displayName);
            btn.setBackgroundColor(0xFF37474F);
        }
    }

    private void checkMap() {
        mStatusText.setText("Checking...");
        mStatusText.setTextColor(0xFFAAAAAA);
        mInstructionsText.setText("");
        mDebugText.setText("");
        for (Button b : mButtons) b.setEnabled(false);

        RobotApi.getInstance().getMapName(0, new CommandListener() {
            @Override
            public void onResult(int result, String message, String extraData) {
                if (mActivity == null) return;
                mActivity.runOnUiThread(() -> {
                    if (TextUtils.isEmpty(message)) {
                        mStatusText.setText("NO MAP LOADED");
                        mStatusText.setTextColor(0xFFFF5252);
                        mInstructionsText.setText(
                            "No map built yet.\n\n" +
                            "1. Open robot Settings (tap top-right corner 5x)\n" +
                            "2. Map Management -> Create New Map\n" +
                            "3. Drive robot around the restaurant\n" +
                            "4. Save map and set Initial Position\n\n" +
                            "Then tap Re-check."
                        );
                    } else {
                        mDebugText.setText("map: " + message + "  |  return point: Stand-by Point");
                        checkLocalization();
                    }
                });
            }
        });
    }

    private void checkLocalization() {
        RobotApi.getInstance().isRobotEstimate(0, new CommandListener() {
            @Override
            public void onResult(int result, String message) {
                if (mActivity == null) return;
                boolean localized = "true".equalsIgnoreCase(message);
                mActivity.runOnUiThread(() -> {
                    if (!localized) {
                        mStatusText.setText("NOT LOCALIZED");
                        mStatusText.setTextColor(0xFFFF9800);
                        mInstructionsText.setText(
                            "Robot is not positioned on the map.\n\n" +
                            "1. Open robot Settings\n" +
                            "2. Map Management -> select your map\n" +
                            "3. Tap 'Set Initial Position', align the\n" +
                            "   robot outline to its real position\n" +
                            "4. Confirm, then tap Re-check here."
                        );
                    } else {
                        mStatusText.setText("Ready — drive robot to each table and tap its button");
                        mStatusText.setTextColor(0xFF4CAF50);
                        mInstructionsText.setText(
                            "Move robot to each TABLE below, then tap its button to save.\n\n" +
                            "The robot automatically returns to 'Stand-by Point' after guiding " +
                            "guests — no entrance setup needed. Just save the 6 table positions.");
                        for (int i = 0; i < mButtons.size(); i++) {
                            Button b = mButtons.get(i);
                            b.setEnabled(true);
                            updateButtonLabel(b, LOCATIONS[i][0], LOCATIONS[i][1]);
                        }
                    }
                });
            }
        });
    }

    private void saveLocation(String locName, String displayName, Button btn) {
        btn.setEnabled(false);
        btn.setText("Reading position...");
        btn.setBackgroundColor(0xFF455A64);

        RobotApi.getInstance().getPosition(0, new CommandListener() {
            @Override
            public void onResult(int result, String message) {
                if (mActivity == null) return;
                try {
                    JSONObject pos = new JSONObject(message);
                    float x     = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_X);
                    float y     = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_Y);
                    float theta = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_THETA);

                    LocationStore.save(mActivity, locName, x, y, theta);

                    mActivity.runOnUiThread(() -> {
                        btn.setText("✓  " + displayName + " — saved (tap to re-save)");
                        btn.setBackgroundColor(0xFF1B5E20);
                        btn.setEnabled(true);
                        mDebugText.setText("Saved " + locName +
                            ": x=" + String.format("%.3f", x) +
                            " y=" + String.format("%.3f", y) +
                            " theta=" + String.format("%.3f", theta));
                    });
                } catch (Exception e) {
                    mActivity.runOnUiThread(() -> {
                        btn.setText("Failed — tap to retry");
                        btn.setBackgroundColor(0xFFB71C1C);
                        btn.setEnabled(true);
                        mDebugText.setText("Error: " + e.getMessage());
                    });
                }
            }
        });
    }

    public static Fragment newInstance() {
        return new MapSetupFragment();
    }
}
