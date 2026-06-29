package com.ainirobot.robotos.fragment;

import android.content.Context;
import android.os.Bundle;
import android.os.RemoteException;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.ainirobot.coreservice.client.Definition;
import com.ainirobot.coreservice.client.RobotApi;
import com.ainirobot.coreservice.client.actionbean.Pose;
import com.ainirobot.coreservice.client.listener.ActionListener;
import com.ainirobot.coreservice.client.listener.CommandListener;
import com.ainirobot.robotos.LocationStore;
import com.ainirobot.robotos.LogTools;
import com.ainirobot.robotos.R;
import com.ainirobot.robotos.TableManager;
import com.ainirobot.robotos.application.RobotOSApplication;

import org.json.JSONObject;

public class NavigatingToTableFragment extends BaseFragment {

    private static final String ARG_LOCATION = "location_name";
    private static final String ARG_LABEL    = "table_label";

    private String mLocationName;
    private String mTableLabel;
    private TextView mStatusText;
    private Button mCancelBtn;
    private boolean mNavigationDone = false;

    public static Fragment newInstance(String locationName, String tableLabel) {
        NavigatingToTableFragment f = new NavigatingToTableFragment();
        Bundle args = new Bundle();
        args.putString(ARG_LOCATION, locationName);
        args.putString(ARG_LABEL, tableLabel);
        f.setArguments(args);
        return f;
    }

    @Override
    public View onCreateView(Context context) {
        View root = mInflater.inflate(R.layout.fragment_navigating_to_table, null, false);
        hideBackView();
        hideResultView();

        mLocationName = getArguments().getString(ARG_LOCATION);
        mTableLabel   = getArguments().getString(ARG_LABEL);

        mStatusText = root.findViewById(R.id.nav_status_text);
        mCancelBtn  = root.findViewById(R.id.btn_cancel_nav);
        mCancelBtn.setOnClickListener(v -> {
            mNavigationDone = true;
            RobotApi.getInstance().stopNavigation(0);
            switchFragment(TableGridFragment.newInstance());
        });

        Pose dest = LocationStore.load(context, mLocationName);
        if (dest == null) {
            mStatusText.setText(mTableLabel + " has no saved position.\n\nGo to Setup Map first.");
            mCancelBtn.setText("BACK");
            mNavigationDone = true;
            return root;
        }

        mStatusText.setText("Heading to " + mTableLabel + "...\nPlease follow me!");
        speak("Welcome! Please follow me, I will guide you to " + mTableLabel);

        // Snapshot current position as the entrance to return to after guiding.
        // This runs concurrently with startNavigation — getPosition is read-only.
        RobotApi.getInstance().getPosition(0, new CommandListener() {
            @Override
            public void onResult(int result, String message) {
                try {
                    JSONObject pos = new JSONObject(message);
                    float x     = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_X);
                    float y     = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_Y);
                    float theta = (float) pos.getDouble(Definition.JSON_NAVI_POSITION_THETA);
                    LocationStore.save(context, "entrance", x, y, theta);
                    LogTools.info("Auto-saved return point: x=" + x + " y=" + y);
                } catch (Exception e) {
                    LogTools.info("getPosition failed, keeping stored entrance: " + e);
                }
            }
        });

        startNavigation(dest);
        return root;
    }

    private void speak(String text) {
        if (RobotOSApplication.getInstance().getSkillApi() != null) {
            RobotOSApplication.getInstance().getSkillApi().playText(text, null);
        }
    }

    private void startNavigation(Pose dest) {
        RobotApi.getInstance().startNavigation(0, dest, 1.5, 60_000L,
            new ActionListener() {
                @Override
                public void onResult(int status, String response) throws RemoteException {
                    if (mNavigationDone) return;
                    mNavigationDone = true;
                    if (status == Definition.RESULT_OK && "true".equals(response)) {
                        TableManager.getInstance().setOccupied(mLocationName);
                        if (mActivity != null) {
                            mActivity.runOnUiThread(() ->
                                switchFragment(ArrivedAtTableFragment.newInstance(mLocationName, mTableLabel))
                            );
                        }
                    } else {
                        updateStatus("Could not reach " + mTableLabel + ".\nTap BACK to try again.");
                        speak("Sorry, I could not reach the table.");
                        if (mActivity != null) mActivity.runOnUiThread(() -> mCancelBtn.setText("BACK"));
                    }
                }

                @Override
                public void onError(int errorCode, String errorString) throws RemoteException {
                    if (mNavigationDone) return;
                    mNavigationDone = true;
                    LogTools.info("Nav error " + errorCode + ": " + errorString);

                    // Robot is already within arrival distance — treat as success
                    if (errorCode == Definition.ERROR_IN_DESTINATION) {
                        TableManager.getInstance().setOccupied(mLocationName);
                        if (mActivity != null) {
                            mActivity.runOnUiThread(() ->
                                switchFragment(ArrivedAtTableFragment.newInstance(mLocationName, mTableLabel))
                            );
                        }
                        return;
                    }

                    String msg;
                    switch (errorCode) {
                        case Definition.ERROR_NOT_ESTIMATE:
                            msg = "Robot not localized.\nOpen Settings and set initial position."; break;
                        case Definition.ERROR_DESTINATION_NOT_EXIST:
                            msg = "Destination error.\nRe-run Setup Map."; break;
                        case Definition.ERROR_DESTINATION_CAN_NOT_ARRAIVE:
                            msg = "Path blocked.\nClear the way and tap BACK to retry."; break;
                        case Definition.ACTION_RESPONSE_ALREADY_RUN:
                            msg = "Navigation busy.\nTap BACK, wait a moment, then try again."; break;
                        case Definition.ACTION_RESPONSE_REQUEST_RES_ERROR:
                            msg = "Robot is busy.\nTap BACK and try again."; break;
                        default:
                            msg = "Navigation error (" + errorCode + ").\nTap BACK and try again.";
                    }
                    updateStatus(msg);
                    speak("Sorry, a navigation error occurred.");
                    if (mActivity != null) mActivity.runOnUiThread(() -> mCancelBtn.setText("BACK"));
                }

                @Override
                public void onStatusUpdate(int status, String data) throws RemoteException {
                    switch (status) {
                        case Definition.STATUS_NAVI_AVOID:
                            updateStatus("Obstacle detected, rerouting...\nPlease wait."); break;
                        case Definition.STATUS_NAVI_AVOID_END:
                            updateStatus("Heading to " + mTableLabel + "...\nPlease follow me!"); break;
                        case Definition.STATUS_START_NAVIGATION:
                            updateStatus("Starting navigation to " + mTableLabel + "..."); break;
                    }
                }
            }
        );
    }

    private void updateStatus(String text) {
        if (mActivity != null) mActivity.runOnUiThread(() -> mStatusText.setText(text));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Only stop if navigation is still active. When mNavigationDone is true the SDK
        // already completed or we already called stop in the cancel handler — calling stop
        // again on a finished navigation is NOT a no-op on this SDK and leaves the service
        // in a half-reset state that blocks the return startNavigation in ArrivedAtTableFragment.
        if (!mNavigationDone) {
            RobotApi.getInstance().stopNavigation(0);
        }
    }
}
