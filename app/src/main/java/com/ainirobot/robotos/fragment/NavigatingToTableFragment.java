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
import com.ainirobot.robotos.LocationStore;
import com.ainirobot.robotos.LogTools;
import com.ainirobot.robotos.R;
import com.ainirobot.robotos.TableManager;
import com.ainirobot.robotos.application.RobotOSApplication;


public class NavigatingToTableFragment extends BaseFragment {

    private static final String ARG_LOCATION = "location_name";
    private static final String ARG_LABEL    = "table_label";

    private String mLocationName;
    private String mTableLabel;
    private TextView mStatusText;
    private Button mCancelBtn;
    private boolean mNavigationDone  = false;
    private boolean m1020Retried     = false;
    private Pose    mDest;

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

        mDest = dest;
        startNavigation(dest, 0.5);
        return root;
    }

    private void speak(String text) {
        if (RobotOSApplication.getInstance().getSkillApi() != null) {
            RobotOSApplication.getInstance().getSkillApi().playText(text, null);
        }
    }

    private void startNavigation(Pose dest, double deviation) {
        RobotApi.getInstance().startNavigation(0, dest, deviation, 120_000L,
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
                    LogTools.info("Nav onStatusUpdate status=" + status + " data=" + data);
                    switch (status) {
                        case Definition.STATUS_START_NAVIGATION:   // 1014
                            updateStatus("Heading to " + mTableLabel + "...\nPlease follow me!"); break;
                        case Definition.STATUS_NAVI_NEAR_DESTINATION: // 1049
                            updateStatus("Almost at " + mTableLabel + "..."); break;
                        case 1051: // STATUS_NAVI_AVOID_IMMEDIATELY — real physical obstacle
                            updateStatus("Obstacle ahead!\nPlease clear the path."); break;
                        case 1020: // STATUS_NAVI_OUT_MAP — position near wall/map edge
                            // SDK fires no further callbacks after 1020. Auto-retry with
                            // wider deviation so the planner targets a point away from the wall.
                            if (mNavigationDone) return;
                            if (!m1020Retried) {
                                m1020Retried = true;
                                LogTools.info("Nav 1020: retrying " + mTableLabel + " with 1.0m deviation");
                                RobotApi.getInstance().stopNavigation(0);
                                updateStatus("Adjusting approach to " + mTableLabel + "...");
                                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                                    () -> { if (!mNavigationDone) startNavigation(mDest, 1.0); }, 800);
                            } else {
                                mNavigationDone = true;
                                LogTools.info("Nav 1020 after retry — giving up");
                                RobotApi.getInstance().stopNavigation(0);
                                updateStatus(mTableLabel + " is too close to a wall to navigate to.\n\nMove robot at least 0.5m from walls,\nre-save in Setup Map, then tap BACK.");
                                speak("Sorry, I cannot reach that table.");
                                if (mActivity != null) mActivity.runOnUiThread(() -> mCancelBtn.setText("BACK"));
                            }
                            break;
                        // STATUS_NAVI_AVOID (1018) = local planner replanning — fires constantly
                        // during normal navigation. Do NOT show "obstacle" — it's misleading.
                        // STATUS_NAVI_AVOID_END (1019) = local planner succeeded — same, ignore.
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
        // Always stop — ensures the nav service is fully idle before ArrivedAtTableFragment
        // starts return navigation. The stop-ack (status=3) that comes back is ignored by
        // both this listener (mNavigationDone guard) and the return listener (status=3 guard).
        RobotApi.getInstance().stopNavigation(0);
    }
}
